"""Train and export one crop-specific MobileNetV2 classifier.

Training is deliberately separate from the API. No model is invented when data is absent.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import random
import sys
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch
from PIL import Image, ImageOps
from torch import nn
from torch.utils.data import DataLoader, Dataset
from torchvision import models, transforms

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "api"))
from labels import ALLOWED_LABELS  # noqa: E402

SEED = 20261113
VALID_PARTITIONS = {"development", "field"}
IMAGE_MEAN = (0.485, 0.456, 0.406)
IMAGE_STD = (0.229, 0.224, 0.225)


@dataclass(frozen=True)
class Row:
    path: Path
    crop: str
    label: str
    group: str
    partition: str


def read_manifest(path: Path, crop: str) -> list[Row]:
    with path.open(newline="", encoding="utf-8") as stream:
        reader = csv.DictReader(stream)
        required = {"path", "crop", "label", "group", "partition"}
        if not required.issubset(reader.fieldnames or ()):
            raise ValueError(f"Manifest needs columns: {sorted(required)}")
        rows = []
        for item in reader:
            if item["crop"] != crop:
                continue
            if item["label"] not in ALLOWED_LABELS[crop]:
                raise ValueError(f"Invalid {crop} label: {item['label']}")
            if item["partition"] not in VALID_PARTITIONS or not item["group"]:
                raise ValueError("Each row needs a valid partition and nonempty group")
            image_path = (ROOT / item["path"]).resolve()
            if not image_path.is_relative_to(ROOT) or not image_path.is_file():
                raise ValueError(f"Missing or outside-project image: {item['path']}")
            rows.append(Row(image_path, crop, item["label"], item["group"], item["partition"]))
    if not rows:
        raise ValueError(f"No images for {crop}")
    return rows


def split_groups(rows: list[Row]) -> dict[str, list[Row]]:
    by_group: dict[str, list[Row]] = defaultdict(list)
    for row in rows:
        by_group[row.group].append(row)
    for group, items in by_group.items():
        if len({(item.label, item.partition) for item in items}) != 1:
            raise ValueError(f"Group {group} mixes labels or partitions")

    result: dict[str, list[Row]] = {name: [] for name in ("train", "val", "test", "field")}
    for label in ALLOWED_LABELS[rows[0].crop]:
        groups = sorted(group for group, items in by_group.items() if items[0].label == label and items[0].partition == "development")
        if len(groups) < 5:
            raise ValueError(f"{label} needs at least five distinct development groups")
        random.Random(SEED + ALLOWED_LABELS[rows[0].crop].index(label)).shuffle(groups)
        n_test = max(1, round(len(groups) * 0.2))
        n_val = max(1, round(len(groups) * 0.2))
        allocations = {
            "test": groups[:n_test],
            "val": groups[n_test:n_test + n_val],
            "train": groups[n_test + n_val:],
        }
        for split, names in allocations.items():
            for group in names:
                result[split].extend(by_group[group])
    for group, items in by_group.items():
        if items[0].partition == "field":
            result["field"].extend(items)
    return result


TRAIN_TRANSFORM = transforms.Compose([
    transforms.Resize(256), transforms.RandomResizedCrop(224, scale=(0.75, 1.0)),
    transforms.RandomHorizontalFlip(), transforms.ToTensor(),
    transforms.Normalize(IMAGE_MEAN, IMAGE_STD),
])
EVAL_TRANSFORM = transforms.Compose([
    transforms.Resize(256), transforms.CenterCrop(224), transforms.ToTensor(),
    transforms.Normalize(IMAGE_MEAN, IMAGE_STD),
])


class LeafDataset(Dataset):
    def __init__(self, rows: list[Row], labels: tuple[str, ...], training: bool):
        self.rows = rows
        self.labels = labels
        self.transform = TRAIN_TRANSFORM if training else EVAL_TRANSFORM

    def __len__(self):
        return len(self.rows)

    def __getitem__(self, index):
        row = self.rows[index]
        with Image.open(row.path) as source:
            image = ImageOps.exif_transpose(source).convert("RGB")
        return self.transform(image), self.labels.index(row.label)


def evaluate(model: nn.Module, loader: DataLoader, device: torch.device) -> tuple[np.ndarray, np.ndarray]:
    model.eval()
    actual, probabilities = [], []
    with torch.no_grad():
        for images, labels in loader:
            logits = model(images.to(device))
            actual.extend(labels.numpy().tolist())
            probabilities.extend(torch.softmax(logits, dim=1).cpu().numpy().tolist())
    return np.asarray(actual, dtype=np.int64), np.asarray(probabilities, dtype=np.float64)


def choose_threshold(actual: np.ndarray, probabilities: np.ndarray, unsupported_index: int) -> float:
    """Lowest threshold reaching 90% accuracy on accepted validation photos.

    If validation cannot meet the target with at least 20% coverage, abstain on all.
    """
    predicted = probabilities.argmax(axis=1)
    scores = probabilities.max(axis=1)
    margin = np.sort(probabilities, axis=1)[:, -1] - np.sort(probabilities, axis=1)[:, -2]
    for threshold in np.arange(0.50, 0.991, 0.01):
        accepted = (scores >= threshold) & (margin >= 0.15) & (predicted != unsupported_index)
        if accepted.mean() >= 0.20 and (predicted[accepted] == actual[accepted]).mean() >= 0.90:
            return round(float(threshold), 2)
    return 1.0


def metrics(actual: np.ndarray, probabilities: np.ndarray, labels: tuple[str, ...], threshold: float) -> dict:
    if len(actual) == 0:
        return {"count": 0}
    predicted = probabilities.argmax(axis=1)
    matrix = [[int(((actual == i) & (predicted == j)).sum()) for j in range(len(labels))] for i in range(len(labels))]
    per_class = {}
    for i, label in enumerate(labels):
        tp = matrix[i][i]
        precision = tp / max(1, sum(matrix[row][i] for row in range(len(labels))))
        recall = tp / max(1, sum(matrix[i]))
        f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
        per_class[label] = {"precision": round(precision, 4), "recall": round(recall, 4), "f1": round(f1, 4), "support": int((actual == i).sum())}
    scores = probabilities.max(axis=1)
    margin = np.sort(probabilities, axis=1)[:, -1] - np.sort(probabilities, axis=1)[:, -2]
    accepted = (scores >= threshold) & (margin >= 0.15) & (predicted != labels.index("unsupported"))
    return {
        "count": len(actual), "macro_f1": round(sum(x["f1"] for x in per_class.values()) / len(labels), 4),
        "confusion_matrix": matrix, "labels": labels, "per_class": per_class,
        "accepted_coverage": round(float(accepted.mean()), 4),
        "accepted_accuracy": round(float((predicted[accepted] == actual[accepted]).mean()), 4) if accepted.any() else None,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--crop", choices=ALLOWED_LABELS, required=True)
    parser.add_argument("--epochs", type=int, default=12)
    parser.add_argument("--batch-size", type=int, default=24)
    args = parser.parse_args()
    if args.epochs < 1 or args.batch_size < 1:
        parser.error("epochs and batch-size must be positive")
    random.seed(SEED)
    np.random.seed(SEED)
    torch.manual_seed(SEED)
    rows = read_manifest(args.manifest, args.crop)
    splits = split_groups(rows)
    labels = ALLOWED_LABELS[args.crop]
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    loaders = {
        name: DataLoader(LeafDataset(items, labels, name == "train"), batch_size=args.batch_size, shuffle=name == "train")
        for name, items in splits.items() if items
    }
    model = models.mobilenet_v2(weights=models.MobileNet_V2_Weights.DEFAULT)
    model.classifier[1] = nn.Linear(model.last_channel, len(labels))
    model.to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=1e-4)
    criterion = nn.CrossEntropyLoss()
    best_loss = float("inf")
    best_state = None
    for epoch in range(args.epochs):
        model.train()
        for images, targets in loaders["train"]:
            optimizer.zero_grad()
            loss = criterion(model(images.to(device)), targets.to(device))
            loss.backward()
            optimizer.step()
        actual_val, prob_val = evaluate(model, loaders["val"], device)
        val_loss = -np.log(np.clip(prob_val[np.arange(len(actual_val)), actual_val], 1e-9, 1)).mean()
        print(f"epoch {epoch + 1}/{args.epochs}: validation loss {val_loss:.4f}")
        if val_loss < best_loss:
            best_loss = val_loss
            best_state = {key: value.cpu().clone() for key, value in model.state_dict().items()}
    model.load_state_dict(best_state)
    model.to(device)
    actual_val, prob_val = evaluate(model, loaders["val"], device)
    threshold = choose_threshold(actual_val, prob_val, labels.index("unsupported"))
    report = {"crop": args.crop, "seed": SEED, "threshold": threshold, "split_counts": {name: len(items) for name, items in splits.items()}}
    for name in ("val", "test", "field"):
        if name in loaders:
            actual, probabilities = evaluate(model, loaders[name], device)
            report[name] = metrics(actual, probabilities, labels, threshold)
        else:
            report[name] = {"count": 0}
    model.eval().cpu()
    model_dir = ROOT / "api" / "models"
    model_dir.mkdir(parents=True, exist_ok=True)
    output = model_dir / f"{args.crop}.onnx"
    torch.onnx.export(model, torch.zeros(1, 3, 224, 224), str(output), input_names=["image"], output_names=["logits"], opset_version=17)
    digest = hashlib.sha256(output.read_bytes()).hexdigest()[:12]
    version = f"{args.crop}-mobilenetv2-{digest}"
    (model_dir / f"{args.crop}.json").write_text(json.dumps({"labels": labels, "threshold": threshold, "min_margin": 0.15, "version": version}, indent=2), encoding="utf-8")
    report_dir = ROOT / "ml" / "reports"
    report_dir.mkdir(exist_ok=True)
    (report_dir / f"{args.crop}.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"Saved {output} and report; field images: {report['field']['count']}")


if __name__ == "__main__":
    main()
