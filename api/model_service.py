"""Model loading and preprocessing shared by the HTTP service."""

from __future__ import annotations

import io
import json
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image, ImageOps, UnidentifiedImageError
from labels import ALLOWED_LABELS, CROPS

MAX_UPLOAD_BYTES = 5 * 1024 * 1024


class InvalidImage(ValueError):
    pass


@dataclass(frozen=True)
class Prediction:
    condition: str | None
    confidence: float
    status: str
    model_version: str


def decode_image(payload: bytes) -> np.ndarray:
    if not payload or len(payload) > MAX_UPLOAD_BYTES:
        raise InvalidImage("Image must be between 1 byte and 5 MB")
    try:
        with Image.open(io.BytesIO(payload)) as source:
            if source.format not in ("JPEG", "PNG"):
                raise InvalidImage("Only JPEG and PNG images are supported")
            if source.width < 160 or source.height < 160:
                raise InvalidImage("Image is too small; use at least 160 x 160 pixels")
            if source.width * source.height > 24_000_000:
                raise InvalidImage("Image dimensions are too large")
            image = ImageOps.exif_transpose(source).convert("RGB")
    except (UnidentifiedImageError, OSError, ValueError) as exc:
        if isinstance(exc, InvalidImage):
            raise
        raise InvalidImage("Image could not be decoded") from exc

    # Match ml/train.py validation preprocessing: resize shortest side to 256,
    # center crop to 224, then ImageNet normalization in CHW order.
    width, height = image.size
    scale = 256 / min(width, height)
    image = image.resize((round(width * scale), round(height * scale)), Image.Resampling.BILINEAR)
    left = (image.width - 224) // 2
    top = (image.height - 224) // 2
    image = image.crop((left, top, left + 224, top + 224))
    array = np.asarray(image, dtype=np.float32) / 255.0
    array = (array - np.array([0.485, 0.456, 0.406], dtype=np.float32)) / np.array(
        [0.229, 0.224, 0.225], dtype=np.float32
    )
    return np.transpose(array, (2, 0, 1))[None, ...].copy()


class ModelRegistry:
    def __init__(self, directory: Path):
        self.directory = directory
        self.models: dict[str, tuple[ort.InferenceSession, dict]] = {}
        for crop in CROPS:
            manifest_path = directory / f"{crop}.json"
            model_path = directory / f"{crop}.onnx"
            if not manifest_path.exists() or not model_path.exists():
                continue
            manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
            if tuple(manifest.get("labels", ())) != ALLOWED_LABELS[crop]:
                raise ValueError(f"Unexpected label order for {crop}")
            if not (0.0 < float(manifest.get("threshold", 0)) <= 1.0):
                raise ValueError(f"Invalid threshold for {crop}")
            session = ort.InferenceSession(str(model_path), providers=["CPUExecutionProvider"])
            self.models[crop] = (session, manifest)

    def ready(self, crop: str) -> bool:
        return crop in self.models

    def predict(self, crop: str, image: np.ndarray) -> Prediction:
        session, manifest = self.models[crop]
        input_name = session.get_inputs()[0].name
        logits = session.run(None, {input_name: image})[0][0].astype(np.float64)
        probabilities = np.exp(logits - logits.max())
        probabilities /= probabilities.sum()
        order = np.argsort(probabilities)[::-1]
        winner = int(order[0])
        confidence = float(probabilities[winner])
        margin = confidence - float(probabilities[int(order[1])])
        label = manifest["labels"][winner]
        uncertain = (
            label == "unsupported"
            or confidence < float(manifest["threshold"])
            or margin < float(manifest.get("min_margin", 0.15))
        )
        return Prediction(
            condition=None if uncertain else label,
            confidence=round(confidence, 4),
            status="uncertain" if uncertain else "supported",
            model_version=str(manifest["version"]),
        )
