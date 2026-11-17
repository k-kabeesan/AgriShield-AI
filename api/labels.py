"""Stable condition codes shared by training and serving."""

CROPS = ("rice", "tomato", "chilli")
ALLOWED_LABELS = {
    "rice": ("healthy", "bacterial_leaf_blight", "brown_spot", "unsupported"),
    "tomato": ("healthy", "early_blight", "late_blight", "unsupported"),
    "chilli": ("healthy", "cercospora_leaf_spot", "leaf_curl_symptoms", "unsupported"),
}
