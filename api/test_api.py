import io
from pathlib import Path

from fastapi.testclient import TestClient
from PIL import Image

import main
from model_service import ModelRegistry, Prediction

client = TestClient(main.app)


def photo() -> bytes:
    output = io.BytesIO()
    Image.new("RGB", (256, 256), (80, 140, 60)).save(output, format="JPEG")
    return output.getvalue()


def test_health_reports_missing_models():
    response = client.get("/healthz")
    assert response.status_code == 200
    assert response.json()["models_ready"] == {"rice": False, "tomato": False, "chilli": False}


def test_missing_model_never_returns_a_diagnosis():
    response = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "model_not_ready"


def test_bad_crop_is_rejected():
    response = client.post("/v1/diagnose", data={"crop": "banana"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
    assert response.status_code == 400
    assert response.json()["detail"]["code"] == "unsupported_crop"


def test_valid_photo_contract_without_a_real_model(monkeypatch):
    class FakeRegistry:
        def ready(self, crop):
            return True

        def predict(self, crop, tensor):
            assert crop == "rice"
            assert tensor.shape == (1, 3, 224, 224)
            return Prediction("healthy", 0.91, "supported", "test-model")

    monkeypatch.setattr(main, "registry", FakeRegistry())
    response = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
    assert response.status_code == 200
    assert response.json() == {"condition": "healthy", "confidence": 0.91, "status": "supported", "model_version": "test-model"}


def test_invalid_photo_rejected_with_model_available(monkeypatch):
    class FakeRegistry:
        def ready(self, crop):
            return True

    monkeypatch.setattr(main, "registry", FakeRegistry())
    response = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", b"not a photo", "image/jpeg")})
    assert response.status_code == 400
    assert response.json()["detail"]["code"] == "invalid_image"


def test_model_directory_does_not_require_placeholder_predictions(tmp_path: Path):
    registry = ModelRegistry(tmp_path)
    assert not registry.ready("rice")


def test_security_headers_present():
    response = client.get("/healthz")
    assert response.headers.get("x-content-type-options") == "nosniff"
    assert response.headers.get("cache-control") == "no-store"
    assert response.headers.get("x-frame-options") == "DENY"


def test_api_key_enforced_when_configured(monkeypatch):
    monkeypatch.setenv("AGRISHIELD_API_KEY", "secret-key-123")
    main._rate_buckets.clear()
    unauthorized = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
    assert unauthorized.status_code == 401
    assert unauthorized.json()["detail"]["code"] == "unauthorized"

    authorized = client.post(
        "/v1/diagnose",
        headers={"X-API-Key": "secret-key-123"},
        data={"crop": "rice"},
        files={"image": ("leaf.jpg", photo(), "image/jpeg")},
    )
    assert authorized.status_code == 503


def test_rate_limiting_enforced(monkeypatch):
    monkeypatch.setenv("AGRISHIELD_RATE_LIMIT_PER_MIN", "2")
    main._rate_buckets.clear()
    for _ in range(2):
        resp = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
        assert resp.status_code == 503
    limited = client.post("/v1/diagnose", data={"crop": "rice"}, files={"image": ("leaf.jpg", photo(), "image/jpeg")})
    assert limited.status_code == 429
    assert limited.json()["detail"]["code"] == "rate_limited"
