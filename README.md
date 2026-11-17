# AgriShield AI

Android farmer app and hosted crop leaf diagnosis API for rice, tomato, and chilli.

## Current status

The app and API source are implemented. **No trained model or reviewed translations are bundled.** Until models are trained, `POST /v1/diagnose` returns `503 model_not_ready`; the app shows an honest service error. Guidance text is marked draft until an agricultural expert reviews each language. Do not present this build as a validated diagnostic tool.

## Repository

- `android/` — Kotlin, Jetpack Compose, CameraX, gallery picker, locale picker, scan history, and results UI.
- `api/` — FastAPI image validation and ONNX inference. Uploads are discarded after each request.
- `ml/` — grouped image splits, MobileNetV2 training, evaluation, and ONNX export.
- `guidance/` — draft condition content and source links, copied into Android assets.

## Run the API

Use Python 3.11 or 3.12. From `api/`:

```sh
python -m venv .venv
.venv/Scripts/activate  # Windows PowerShell: .venv\Scripts\Activate.ps1
pip install -r requirements.txt
uvicorn main:app --reload
```

`GET /healthz` reports whether model artifacts are loaded. Model artifacts belong in `api/models/`; see `ml/README.md`. The server reads available models at startup and refuses prediction when the requested crop model is unavailable. It does not retain image uploads after requests; the multipart framework can use temporary files while handling a request.

`POST /v1/diagnose` accepts multipart form fields `crop` (`rice`, `tomato`, or `chilli`) and `image` (JPEG/PNG, maximum 5 MB). A successful response contains `condition` (stable code or `null`), `confidence` (model score from 0 to 1), `status` (`supported` or `uncertain`), and `model_version`. Error responses use `detail.code`, including `model_not_ready`, `unsupported_crop`, `unsupported_media`, and `invalid_image`.

## Build the Android app

Install Android Studio with JDK 17 and Android SDK 35. Open `android/` as a Gradle project. Set `AGRISHIELD_API_BASE_URL` in the build environment to a public HTTPS service, for example `https://your-cloud-run-service.run.app`. The URL is configured at build time and is not entered by farmers. Without a configured service or trained model, the app saves a scan preview locally and explains that analysis is unavailable. Build an APK with Android Studio or `gradle assembleDebug` after installing Gradle 8.9. A debug APK has been built at `android/app/build/outputs/apk/debug/app-debug.apk`. The repository does not include a Gradle wrapper; Android Studio can use its installed Gradle distribution.

Scan history keeps up to 30 small photo previews and their statuses in private app storage on the phone. A farmer can remove a check from its detail screen. The server does not store uploads after a request.

After a leaf check, **Save PDF report** opens Android's document picker. The PDF includes the crop, date, photo preview, status, and any available result guidance. It remains available from History. If analysis is unavailable, the PDF explicitly states that no diagnosis was made.

## Deployment

The `api/Dockerfile` is ready for Cloud Run in `asia-south1` (Mumbai). Build and deploy after models are present. Use a public HTTPS endpoint only for the controlled pilot, cap instances to limit spend, and set a service-level minimum instance to 1 during live demonstrations if cold starts affect latency. Configure the deployed URL in the APK. No cloud credentials are stored in this repository.

## Release gate

Before farmer use: train and independently test all crop models; obtain Sri Lankan field images; review model output and all guidance in Sinhala, Tamil, and English with an agricultural officer or plant pathologist; record their approval in `guidance/REVIEW.md`; verify latency and network error handling on actual Android phones. The proposal's macro F1 >= 0.85 and response < 3 seconds are targets to measure, not current claims.
