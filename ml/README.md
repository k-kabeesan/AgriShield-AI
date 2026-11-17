# Model training

This repository contains no leaf images or trained models. Download original (not augmented) images from the cited dataset pages, check each dataset's current license, and record attribution. Do not mix augmented versions of one photo across splits.

Suggested sources:

- Rice: [RiceLeafBD](https://data.mendeley.com/datasets/kx9rx8p2mz/1), CC BY 4.0. Select healthy, bacterial leaf blight, and brown spot.
- Tomato: [Tomato Leaf Dataset v2](https://data.mendeley.com/datasets/bpfd9cns5g/2), CC BY 4.0. Select healthy, early blight, and late blight.
- Chilli: [Chili Leaf Disease Dataset v1](https://data.mendeley.com/datasets/wzc6r6w5w5/1). Select healthy, Cercospora leaf spot, and leaf curl symptoms. The dataset page has conflicting license descriptions; confirm the allowed use with the publisher before using it in a hosted release.

Collect separate `unsupported` photos for each crop: non-leaf objects, leaves from other crops, and unsupported symptoms. Have the expert review labels. Collect Sri Lankan field photos for the untouched `field` partition. Do not copy the same plant, near-duplicate, or augmented photo into multiple groups.

Create `data/manifest.csv` with columns:

```csv
path,crop,label,group,partition
data/raw/rice/healthy/plant001.jpg,rice,healthy,rice-farm1-plant001,development
data/field/rice/plant101.jpg,rice,brown_spot,rice-farm2-plant101,field
```

`path` is relative to the repository root. `group` identifies one original plant or capture session. All photos from that group stay in one split. The trainer makes deterministic train/validation/test splits within `development`; `field` is evaluated separately. Each class needs at least five distinct development groups. Run one crop at a time:

```sh
pip install -r ml/requirements.txt
python ml/train.py --manifest data/manifest.csv --crop rice --epochs 12
python ml/train.py --manifest data/manifest.csv --crop tomato --epochs 12
python ml/train.py --manifest data/manifest.csv --crop chilli --epochs 12
```

The script writes `api/models/<crop>.onnx`, `api/models/<crop>.json`, and `ml/reports/<crop>.json`. Training downloads ImageNet MobileNetV2 weights on first use. Model confidence is a model score, not a probability that a field diagnosis is correct. Thresholds are selected on validation only, then frozen for test evaluation. Examine the report and field failures with the agricultural expert before release.
