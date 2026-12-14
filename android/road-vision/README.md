# SKYCOM Road Vision Native — 0.1.0

First experimental native Android build for Galaxy S25 Ultra (ARM64, Android 10+). No WebView and no JavaScript/WASM inference. Java 17 + AndroidX CameraX + ONNX Runtime Android 1.22.0. Native views are intentionally used for the initial benchmark rather than adding Compose dependencies.

## APK

Open the [Road Vision Android APK workflow](https://github.com/SkyCom-s-r-o/skycom-lab/actions/workflows/road-vision-android.yml). Select the latest successful run, download the **SKYCOM-Road-Vision-Android** artifact, extract the ZIP, then install `SKYCOM-Road-Vision-0.1.0-arm64.apk`. GitHub login may be required. The workflow downloads and CPU-smoke-tests actual YOLOP weights, assembles and verifies the debug-signed APK, and publishes SHA256SUMS.txt. No Play Store upload. Debug signing keys may vary between runners, so a later test build may require uninstalling the old app (which deletes imported model data).

## First test

1. Open the APK and allow camera permission; test only while stationary or as a passenger.
2. Select Camera, Foto or Video. The screen renders the exact processed frame; it is not a separate 30 FPS camera preview. Video analysis samples every 250 ms of source time (not real-time playback).
3. YOLOP detects drivable area and lane lines and a general vehicle class. Toggle these separately.
4. Sign detection uses an optional locally imported YOLOv8/v11 ONNX with fixed FP32 NCHW [1,3,H,W], [1,4+classes,N] detection output without embedded NMS and complete class-name metadata. The APK does **not** redistribute third-party sign weights whose distribution terms were not established. The seven-class exported model from the existing AIL Albus pipeline is compatible if exported as documented and its metadata is complete.
5. For a separate experimental candidate, inspect [Ayaan Ali Khan's YOLOv8 sign detector](https://github.com/Ayaan-Ali-Khan/Traffic-Signs-Detection) (repository declares MIT; training/model and dataset rights require separate verification, and coverage of Slovak signs is unverified). If permitted, obtain its [ONNX file](https://raw.githubusercontent.com/Ayaan-Ali-Khan/Traffic-Signs-Detection/e5fc4e5655e6fd7b7a04328d6232d495c456727b/best.onnx) and choose Importovať vlastný ONNX značiek. The app rejects incompatible output shapes and incomplete metadata, so this candidate is not guaranteed to import.
6. Compare CPU and NNAPI modes using the same footage and toggles. NNAPI registration does not establish that any particular NPU/GPU executed the graph; ORT may use CPU and falls back on execution errors. QNN, LiteRT, explicit accelerator profiling and a calibrated Slovak sign detector are future work. No guaranteed FPS improvement. All camera frames and model inference stay local.

## Local build

Install JDK 17, Android SDK 35, Gradle 8.9, obtain the YOLOP model and its license exactly as the workflow does, and run `gradle :app:assembleDebug` in this directory.

YOLOP source: https://github.com/hustvl/YOLOP (MIT, commit 8d8f68df318c71f01d6f813c024df646c7d1978f). ONNX Runtime: https://onnxruntime.ai/ . CameraX: https://developer.android.com/media/camera/camerax/analyze .

Limitations: no specific horizontal symbols, full object taxonomy, tracking, GPS, recording, thermal benchmark or direct QNN support yet. Research prototype, not a driving aid. First APK build and on-device inference need verification. No simulated detections.
