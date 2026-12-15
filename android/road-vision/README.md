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


## Vehicle Intelligence – 0.3.0 (noncommercial experiment)

Use **Identifikátor vozidiel** in the main activity, then **Kamera**. Point the rear camera at one parked car and fill the center of the image. Automatic classification is enabled (minimum 2 s between captures); tap Identifikovať for an immediate capture or Fotka for a local picture. The classifier returns the actual make/model/generation and model-year interval from AutoVision v5.13.0, or rejects uncertain/background cases. Exact production year, engine and trim cannot generally be identified visually. Top three candidates are displayed. Color is a central-region heuristic, not verified paint data. Optional Android Slovak TTS depends on installed language support. No GPS, plate OCR, owner lookup or networking in this mode.

AutoVision v5.13.0 (EfficientNet-V2-S, 384x384 RGB, 897 classes including background) is bundled by CI with all four upstream SHA-256 checks and the required notice. The released weights are licensed PolyForm Noncommercial 1.0.0; user confirmed noncommercial use. Do not use for company internal business, paid services or future commercial Sentrymo integration without the appropriate separate license. License: https://github.com/bmoldo/carvision/blob/44be6cee5e6cb09c0459fd3e8a6d30404ab2db59/LICENSE . Required Notice: Copyright (c) 2026 AutoVision / Bogdan Moldovan. Release: https://github.com/bmoldo/carvision/releases/tag/v5.13.0 .

TensorFlow Lite GPU delegate is preferred on a single worker thread, with CPU fallback at initialization and inference. Actual GPU graph partitioning, NPU and device performance are not verified; direct QNN is not implemented. Catalog coverage is intentionally limited; a Fabia III 2018 facelift model-family note cites https://www.skoda-storyboard.com/en/press-kits/design-and-technology-update-for-the-skoda-fabia/skoda-fabia-comprehensive-update-for-the-popular-small-car/ . Other technical data is marked unavailable instead of guessed. No comprehensive catalog is included. This is a car classifier, not a motorcycle classifier. The APK includes models; no model download is needed on device. Build and actual device recognition need verification.


## v0.5.0 — Road Test Edition

Camera opens in fullscreen AI mode. A single full-size stage is used; raw preview and synchronized AI frames are never shown as two small stacked views. Bottom controls: Menu, AI/LIVE/2D (cycle), AI functions (live toggles), Stop. Screen stays awake while the activity is visible. Camera analysis requests 1280×720; Fast caps processed long edge at 960, Balanced at 1280, Eco at 640 (does not override actual camera resolution). Exact model identification defaults off and may be enabled live. FPS output is smoothed from UI frame delivery, not camera FPS; AI ms is engine time. NNAPI setting still requires stopping/reloading and is not proof of NPU use. Specialized European sign weights remain unbundled pending license and compatibility verification; STOP from YOLOX and custom ONNX import remain available. 2D schematic is not metric 3D. Use as a passenger or with recorded footage; not an ADAS. Debug APK may require uninstall of the previous build if CI signing certificates differ.


## v0.5.1 — Camera recovery

CameraX preview remains visible and attached underneath the AI image. Until the first successful inference, the live camera is shown. AI processing failure keeps the raw preview running, displays an error, and allows retry by stopping and starting the camera. If combined use cases cannot bind, preview-only is attempted. GPS permission is no longer requested automatically at camera startup: enable it from the GPS toggle (off/on) or Android app settings while parked. No hardware-camera validation was performed in CI.


## v0.6.0 — Replay and performance foundation

Local video uses Android MediaPlayer + TextureView, with play/pause, seek bar, ±10 s, 0.25–2× and RAW/AI/2D modes. AI samples the decoded texture on demand (one in flight); its output shows the exact sampled frame, not an overlay on a later frame. Seek/mode changes invalidate in-flight results. RAW playback is independent of AI. AI playback may lag or skip frames. Video samples are not logged with GPS. CPU is default; QNN HTP (ORT 1.24.1 Android QNN AAR) and NNAPI are selectable while stopped. Accelerator failures fall back to CPU; first eight model runs produce an ORT node-provider summary where supported, not a guaranteed NPU utilization measurement. Reused model input buffers and early rejection of low objectness anchors reduce allocation and postprocessing costs. Camera capture has a separate executor and drops frames while one inference is in flight. No on-device performance measurement, quantized model, full tracking, multi-rate scheduler or GPU renderer is claimed. 20 FPS remains a target. Test using local video or a passenger, never as ADAS.

CPU mode now runs independent YOLOP and YOLOX inference concurrently (3 ORT threads per session), while shared accelerator workloads remain serialized. Results still originate from the same input frame. Tap the fullscreen FPS text or use AI functions → Performance monitor for the most recent module times, accelerator profile and Android thermal status. Unit tests cover replay seek bounds, time formatting and input scaling; they do not exercise Android decoding or camera hardware.


## v0.6.1 — Accelerator switching

Accelerator selection is available from the main menu and AI functions. Camera/video decoder stays open while the models reload on the serialized inference worker. Raw video continues at the current position; paused video remains paused and is reanalyzed. In-flight results from the previous accelerator are discarded. Selection persists after successful model reload; on reload failure the previous engine remains in use. Requested backend, loaded choice, model-specific provider evidence and CPU fallback exception are shown in Performance Monitor. A preview-only camera binding failure still requires restarting the camera to restore analysis. QNN HTP is experimental and may fall back to CPU; profiling is not proof of full NPU offload. Android device verification remains necessary.


## v0.6.2 — Stable APK signing

GitHub Actions no longer publishes a transiently signed debug APK. It re-signs the debug build with the persistent project PKCS#12 key, verifies the APK and matches the certificate SHA-256 against the pinned repository variable. Missing settings or a certificate mismatch fail the build before publication. One-time migration: uninstall the previously installed transiently signed APK (export CSV beforehand), then install the first persistently signed build. All later builds must use the same key and a nondecreasing versionCode; retain an encrypted offline backup of the keystore and its password. The APK remains a debuggable experimental build, not a production release.

### One-time setup (Windows PowerShell)

Install JDK 17 and GitHub CLI, authenticate with `gh auth login`, then from the repository root run `powershell -ExecutionPolicy Bypass -File android/road-vision/scripts/setup-signing.ps1`. The script stores the key outside the repo under your user profile, refuses to replace an existing pinned fingerprint with a different certificate, uploads the encrypted GitHub Actions secrets and sets the public certificate fingerprint. Back up the key and password securely. Trigger the workflow with `gh workflow run road-vision-android.yml --repo SkyCom-s-r-o/skycom-lab --ref main`.


## v0.6.3 — DSP access and truthful backend reporting

Adds optional Android native library declarations for libcdsprpc.so and libOpenCL.so and configures ADSP_LIBRARY_PATH before QNN session creation, retaining extracted JNI packaging. Logs whether v79 stub/skel files exist. A profile containing only CPU events is explicitly displayed as CPU / zero offload; concurrent CPU inference is permitted for CPU-only profiles. Backend status refreshes as frames arrive. Existing ONNX models and dependency versions are unchanged to isolate the manifest/path changes. Related upstream reports: https://github.com/microsoft/onnxruntime/issues/31353 and https://github.com/onnxruntime/onnxruntime-qnn/issues/715. These changes do not guarantee HTP operation on Galaxy S25 Ultra; collect Logcat and repeat profiling. Stable signing remains mandatory.


### CI test build when signing is not configured

When all three persistent signing settings are absent, CI builds a separate `sk.skycom.roadvision.test` debug app, launcher label `Road Vision TEST`, artifact `SKYCOM-Road-Vision-TEST`. It installs alongside the regular application and uses a separate data directory. Its transient debug certificate may require uninstalling the TEST app before installing another test build. This is not a regular update. A partially configured signing setup or certificate mismatch still fails closed; when all three settings exist, only the regular persistently signed APK is published. Both paths verify APK signature and application ID before upload. To enable normal upgrades, complete the one-time signing setup above.


CI retries Gradle up to three times only for recognized transient repository/network errors (HTTP 429/502/503/504, timeouts, resets), with 60/120-second backoff. Other errors fail immediately; existing dependency versions, signing checks and APK verification are unchanged.


### QA — accelerator diagnostics

QA adds verbose ORT session logging for QNN, model-specific session initialization timing, available EP reporting and rejection of an unavailable NNAPI selection. This is diagnostic only; it does not force strict CPU fallback disabling or guarantee HTP offload. Android Logcat: filter `RoadVision`, `onnxruntime`, `QNN`, `HTP`, `FastRPC`, `cdsp` during a QNN switch. Verbose QNN logging can affect benchmark results. Build locally on QA; no automatic APK workflow on QA.


### QA2 — supported backend selection

The spinner and quick-settings dialog list only execution providers reported by the bundled ORT runtime (CPU/QNN in the current device log). An unsupported persisted NNAPI choice is reset to CPU at startup before model creation. The label `0.6.3 QA2` and startup Logcat marker distinguish this local diagnostic revision. QNN availability is not proof of HTP offload. No runtime or model change; local build and hardware validation still required.


### QA3 — stage timings and replay sampling

The Performance Monitor now splits YOLOP/YOLOX latency into preprocessing, ORT invocation (including tensor handling and one-time profiling work), and postprocessing. Segmentation scratch arrays and software mask bitmap are reused, clearing every pixel each pass; model inputs and outputs remain unchanged. Video replay checks for AI samples every 16 ms rather than 50 ms, updates the timeline every 200 ms and samples a new texture frame unless explicit paused-frame reanalysis is requested. One-in-flight backpressure and exact-frame rendering are retained. The change is not a measured performance guarantee; test on the device. No CI run on QA.


### QA4 — bulk tensor preprocessing

Reuses one heap float staging array per ONNX model, packs planar RGB/BGR using precomputed normalization tables, and performs a single bulk copy into the reusable native-order direct FloatBuffer instead of individual direct-buffer writes. Reuses the input Canvas, Paint and Rect. Input scaling, padding, channel order, FP32 normalization and output handling are unchanged. Extra staging memory is approximately 4.7 MiB for YOLOP and 2 MiB for YOLOX. Added PixelTensorTest for exact float equivalence, channel order, repeated writes and invalid dimensions. On-device performance and Gradle integration require local verification; no CI on QA.


### QA5 — Traffic lights

A separate Semafory switch and Iba semafory preset are available in main and fullscreen AI settings. The preset disables lane, vehicle, sign, identity and plate OCR processing, retaining YOLOX traffic-light detection only. The detector still runs its full COCO graph; unwanted categories are filtered before NMS. The color state is an experimental RGB heuristic on the actual detected crop, not a trained traffic-light state model. Small, dark, ambiguous and conflicting colors return unknown. Short IoU association with a 600 ms limit suppresses a contradictory state until repeated; unknown evidence never shows stale color. 2D shows an actual three-lamp symbol at the detected image position; RAW/AI shows current detected color, not an instruction to drive. No relevance, arrow direction, red+amber classification, calibrated depth or 3D is claimed. Unit tests cover synthetic color evidence and transitions only, not real-world accuracy. Use footage or passenger testing; no ADAS. QA only; no pipeline.


### QA6 — Independent thresholds, video UI and detailed traffic-light detection

Objects, traffic lights and signs have independent confidence thresholds (default 55%, range 10–90%, persisted, ±5 buttons and sliders). Changing a threshold invalidates old results and reanalyzes the current paused replay frame without resuming playback. The compact replay menu hides large settings blocks while keeping the video timeline, playback buttons and AI settings accessible; new photo/video selection replaces the old source only after a file is selected. Disabled source buttons are visibly dimmed during model loading. Optional Detail semaforov runs an additional YOLOX pass on the upper 65% of the current frame and merges detections by IoU. This can improve small-object recall but is slower and is not guaranteed to detect every signal. No lane-to-signal assignment or direction classification is claimed. Built-in signs are still optional assets/signs.onnx; a custom import is supported. No model weights changed. QA only; no automatic CI.


### QA7 — Reviewed traffic-sign model packaging

The existing imported-model path is retained. A separately built-in ONNX pack can be added from a reviewed local file through three Gradle properties: roadVisionSignsModel, roadVisionSignsSha256 and roadVisionSignsNotice. The build verifies SHA-256 and bundles the model, fingerprint and attribution/licence notice; Android verifies the extracted file and loads it automatically. User-imported signs.onnx has priority, with fallback to the bundled model if invalid. No automatic download or third-party model redistribution is enabled until licence and dataset provenance are approved. STOP fallback is explicit when no compatible model exists. See docs/traffic-sign-models.md for the model review and offline build steps. QA only; no automatic CI. Device validation remains required.


### QA8 — Material 3 player and settings redesign

MainActivity uses Material Components 1.12.0, Theme.Material3.DayNight.NoActionBar and DynamicColors where supported. The existing Java/CameraX/ORT engine and VehicleActivity are retained. The main screen has a persistent media stage, source actions, segmented RAW/AI/2D selector, playback transport, and scrollable grouped settings; landscape uses a two-column layout. Fullscreen is an independent layout flag: the same MediaPlayer, TextureView, clock, playback speed, pause state, visualization and AI revision are retained, and settings are hidden. Tap the stage in fullscreen to hide/show controls; Back or the fullscreen-exit icon exits fullscreen. Stop pauses and seeks to zero without unloading the video; Close source explicitly releases it. Diagnostics switch controls top/bottom overlays and persists across launches. Capture button uses PixelCopy of the displayed media stage (including overlays when enabled, excluding external controls) and saves PNG to MediaStore Pictures/SKYCOM Road Vision. No model or acceleration changes, no CI on QA. Android build and device UI testing required.

Device acceptance checklist: [QA8 player UI](docs/qa8-player-ui.md). The diagnostic overlay reports selected backend (not guaranteed offload), frame time and last AI stage measurements; RAW replay explicitly indicates AI analysis is paused. Primary video and play actions use filled Material buttons.


### QA9 — Temporal object and traffic-light stability

A lightweight class-family IoU tracker associates objects across analyzed frames. Strong detections appear immediately; three consecutive strong observations confirm a track. A confirmed track survives at most three consecutive weak/missing observations and 400 ms from last strong observation, then expires. Acquisition uses the configured confidence; retention is up to 15 percentage points lower (floor 10%) and never creates new tracks. Retained objects are marked as tracked; retained signals are neutral, not stale lamp colors. Car, bus and truck detections are deduplicated and associated as one family. Heavy labels require three consecutive reliable observations (score >=60%, margin >=12 percentage points over competing motor-vehicle classes); otherwise the generic vehicle label is used, with temporal label hysteresis. No shape-based guessing or additional network is used. Retained boxes are excluded from OCR and vehicle identity classification. Tracker resets on source, replay revision, changed live settings or frame dimensions. New defaults: objects 35%, signals 60%, signs 55%; existing saved preferences preserved. Added pure Java temporal tests. This is short-term visualization stabilization, not motion prediction or a safety system. Android integration/performance and real-world accuracy require device validation. QA only; no automatic CI.


### QA10 — Local research traffic-sign model preparation

For a local non-commercial DEBUG test, use `powershell -File scripts/prepare-signs-research.ps1 -ResearchOnly` from the Android project directory in an isolated environment with Python 3.11. This downloads a pinned StreetSignSense YOLO12n checkpoint (publisher SHA-256 checked), exports a static 640x640 FP32 ONNX (optional 416), validates the 63-class metadata/output and performs a CPU finite-output smoke test. Writes ignored `sign-model.local.properties`; Gradle packages the result in DEBUG builds automatically, not release builds. No model is downloaded by CI/Gradle. Third-party PT uses pickle; run isolated without credentials. Distribution rights remain unresolved. No ONNX artifact or measured device accuracy is claimed by this commit.


### QA11 — Traffic sign pictograms

Original vector-style Canvas illustrations replace text badges for recognized sign labels, in AI and 2D modes. The strict SignCatalog uses explicit aliases, including published StreetSignSet examples `forb_speed_over_50`, `prio_give_way`, `stop`, `info_parking` (https://huggingface.co/datasets/AlessandroFerrante/StreetSignSet). Speed numbers are parsed only from recognized limit-label patterns, never arbitrary numeric IDs. Unsupported labels retain text. Pictograms are schematic, not certified national artwork. During moving video/live analysis, a sign needs three consecutive strong observations, then may be retained by QA9 hysteresis; retained detections do not enter the log. Single photos and paused replay are processed as single images (no repeated-frame confirmation); they show fresh detections without temporal claims. The 2D strip displays up to five recent distinct known signs, expires after 1.8 s of analysis clock, and clears on source/seek/settings reset; it is not an active speed limit or lane-applicability store. No new model weights; QA10 local debug model preparation still required for extended classes. Pure Java tests added; device rendering and Android compilation unverified. QA only; no pipeline.


### QA12 — STOP sanity check and model diagnostics

A candidate STOP from either COCO or the specialized ONNX must show a substantial red field in the center and inner disc of its unmodified image crop. A speed-limit sign with a white center and red rim should fail this check. Tiny, ambiguous, or incorrectly cropped STOP predictions may also be rejected; this is a conservative heuristic, not a trained sign recognizer. Rejected above-threshold candidates show a neutral `Značka · neurčená` label and are excluded from confirmation, recent pictograms and logging. Retained STOP boxes are rechecked on current pixels. Diagnostic overlay identifies whether the active sign source is COCO-only or a specialized ONNX pack. No new weights or OCR speed recognition are added. Added pure Java tests; Android device accuracy and performance require validation. QA only.


### QA13 — Independent OCR verification of speed signs

Specialized speed-limit and end-limit predictions require fresh on-device ML Kit digit evidence from the original detected crop. Exact numeric text, confidence >=0.85, central text geometry, and a minimum 24x24 source crop are required; upscaling cannot restore detail. OCR agreement allows the label; disagreement in live/moving replay may propose a corrected class only after existing three-consecutive-strong-frame tracking confirms it. Single photo/paused replay disagreement is shown as unknown. Unknown and retained speed detections do not render numeric pictograms or enter logs; uncertain evidence clears speed history. A maximum of two OCR attempts per inference and a shared 100 ms caller-wait budget limit overhead. One task in flight; late results discarded. Multiple simultaneous or distant signs may remain unknown, and OCR can still misread numbers. No automatic driving guidance or lane validity claimed. Diagnostic model→OCR values and time shown. Pure Java rules tests added; actual ML Kit device speed and recognition require validation. QA only; no pipeline.


### QA14 — Persistent local settings

Reuses the existing MainActivity private SharedPreferences file, preserving stored accelerator, thresholds and diagnostics. Restores all detection switches (lanes, objects, traffic lights, signs, detail lights, vehicle identity), capture resolution, preferred RAW/AI/2D view, playback speed, GPS and sign logging before UI binding. Plate OCR defaults off and is persisted only after explicit positive consent; disabling clears the opt-in. No camera or video is automatically opened on launch. Preferred visualization is not overwritten by temporary RAW error fallback or photo compatibility fallback; RAW is used only for camera/video. Fullscreen, current file, seek position, playback state and transient diagnostics remain session state. Playback speed is retained across new videos. Values are written immediately with SharedPreferences.apply(); invalid saved numeric values use defaults or threshold bounds. Existing allowBackup=false retained. No cloud storage, new runtime dependencies or CI. Android compilation and restart/device tests remain to be executed.


### QA15 — Clean schematic view and full StreetSignSet label coverage

AI view retains labels (localized known sign names), bounding boxes and pictograms. Schematic 2D hides all object labels and the recent-sign strip title; signal lamps alone indicate state. Signs have shaded decorative posts with image-space perspective scaling, not measured 3D position. All 63 labels published in StreetSignSet data.yaml (https://huggingface.co/datasets/AlessandroFerrante/StreetSignSet/blob/main/data.yaml) have schematic icon mappings; unknown custom classes use a neutral symbol in 2D and text in AI. Original approximate artwork, not certified Slovak signs. Optional diagnostics remain unchanged. Unit tests cover the published label set; Android build and rendering still require validation. QA only.


### QA16 — Tesla Scene Foundation

New default 2.5D scene renderer (can revert to legacy 2D in settings). SceneFrame holds observed road geometry and actor/control lists. YOLOP masks are sampled at 96x96 within the letterbox content, row runs are grouped into supported lane boundaries, short-term geometry is smoothed and contiguous drivable extents are outlined. Two observed boundaries enclosing the image center near the bottom can produce an ego-lane candidate; other regions remain neutral. Solid/dashed types are experimental continuity candidates, not reliable marking semantics. No direction evidence is available from the current models: do not infer oncoming lanes, shoulders, hatching, double lines or crosswalks from their absence or position. The independent schematic renderer draws an illustrative fixed ego car, actor icons and projected controls without labels. No metric distance, physical ground plane, motion orientation or genuine 3D claimed. AI overlay remains unchanged except object filtering. Separate persisted pedestrian (65%) and bike (45%) thresholds are applied before NMS and during tracking; strict person mode requires three consecutive strong frames during playback/live, plus a conservative aspect and size check. Still images are single-frame. Optional left/right/bottom image-anchor exclusion zones default OFF and may hide real objects if configured incorrectly. No pose network or barrier recognition is added. No new model weights; QA only. Tests added for geometry and options; Android compile and hardware validation outstanding.


## Release 0.7.0 (versionCode 11)

Promotes QA revisions through QA16: Material 3 player and independent fullscreen, screenshots and optional diagnostics, persisted settings, QNN instrumentation and preprocessing improvements, temporal object/signal tracking, independent pedestrian and two-wheel thresholds, optional interior exclusion zones, sign pictograms and bounded local OCR verification, and the independent experimental 2.5D scene renderer with observed lane geometry. Lane direction, metric depth, hatching, shoulders and full road-marking semantics are not implemented. Research sign weights are not included in CI artifacts; reviewed/imported ONNX is needed for extended sign classes, otherwise COCO STOP fallback. Existing AutoVision model remains noncommercial. Research prototype, not ADAS. Main CI runs unit tests and produces a debug APK; signing mode is determined by the existing persistent-key configuration. A successful CI build and hardware validation are not implied by promotion.
