# Traffic-sign model review and offline packaging (QA7)

## Status
No third-party sign model weights are approved or included by this commit.
The application retains YOLOX STOP fallback. Local import still works.
No Slovak recognition accuracy, QNN acceleration or runtime performance is claimed.

## Candidates (reviewed 2026-12-14)
| Candidate | Coverage / format | Licence and blockers |
|---|---|---|
| https://huggingface.co/AlessandroFerrante/StreetSignSenseY12n | YOLO12n, 63 international/European sign classes; published PT checkpoint | Model and StreetSignSet cards declare CC BY 4.0, but dataset combines unnamed Kaggle and external/street mapping images; underlying rights and base YOLO licence must be checked. No automatic checkpoint execution or distribution. |
| https://huggingface.co/dsilbermann/traffic_sign_detection_europe | YOLO26m, 157 classes from six European countries | AGPL-3.0; mixed dataset terms, larger model and export compatibility. |
| https://github.com/risc-mi/atsd | Austrian highway dataset, baseline YOLOv4-tiny and classifiers | Repository Apache-2.0; paper links ASFINAG terms requiring purpose declaration and prohibiting catalogue redistribution. Scope for derived weights needs clarification. Older model format requires a distinct decoder or conversion. |
| https://huggingface.co/Panoramax/classify_de_road_signs | German sign classifier, over 130 categories; not a full scene detector | Etalab 2.0 declared; dataset and base-model terms and detector/classifier integration need review. |

Sources:
- https://huggingface.co/datasets/AlessandroFerrante/StreetSignSet
- https://huggingface.co/datasets/dsilbermann/european_traffic_signs
- https://www.mdpi.com/2306-5729/8/1/16
- https://contentportal.asfinag.at/assets/pdf/Bedingungen_VZK%20ASFINAG_20210726_en.pdf
- https://huggingface.co/Panoramax/detect_face_plate_sign

## Approved pack contract
- Real pretrained detector with fixed FP32 RGB [1,3,H,W], H/W 32–1280.
- Letterbox padding 114, RGB / 255, no normalization beyond that.
- One FP32 decoded output [1,4+C,N], pixel-space xywh, class probabilities, no embedded NMS.
- Complete contiguous class names in ONNX metadata key names, matching C.
- ONNX opset supported by ORT Android 1.24.1; static shape (e.g. 416 or 640).
- Model size max 100 MiB; no external tensor data; verified provenance and SHA-256.
- Licence notice should include source, pinned revision, model licence, dataset attribution, base-model rights, conversion details and distribution approval.
- Before approval run ONNX checker, CPU inference with a real validation image, class-map and coordinate checks, then test QNN on device with representative Slovak footage.

## Local Android Studio build
Place reviewed ONNX and notice outside Git, for example C:/Models/RoadVision/.
Get the reviewed hash independently from the approved release or verification record; do not treat a freshly computed hash as proof of authenticity.

Add these three entries to the user Gradle properties file (~/.gradle/gradle.properties), or pass equivalent -P arguments:

    roadVisionSignsModel=C:/Models/RoadVision/signs.onnx
    roadVisionSignsSha256=<approved 64 hex characters>
    roadVisionSignsNotice=C:/Models/RoadVision/LICENSE-NOTICE.txt

Then build in Android Studio normally. The generated APK contains bundled-signs.onnx, bundled-signs.sha256 and bundled-signs-license.txt. The app extracts and verifies the model and automatically loads it unless a valid imported model is installed. No network access is required at runtime.

CLI: gradle :app:prepareRoadVisionSigns :app:assembleDebug

If none of the properties is set, the build intentionally proceeds without a model. Partial configuration or a hash mismatch fails the build. Do not copy unreviewed model files into the legacy assets/signs.onnx path.

## Future integration
After clearance, pin the approved artifact URL and SHA-256 in a shared asset download manifest, and use the same local build preparation task for CI on main. Keep all QA work isolated until approved. Evaluate Slovak speed limits, priority, prohibition, mandatory, warnings and town boundaries separately; never infer sign applicability to a lane from detection alone.


## QA10: one-time local research preparation

The research candidate is pinned to [revision 01ea831](https://huggingface.co/AlessandroFerrante/StreetSignSenseY12n/commit/01ea831ba91825bbc8c725ef7bb730e15de34fe4). The [publisher file page](https://huggingface.co/AlessandroFerrante/StreetSignSenseY12n/blob/main/streetsignsense-yolo12n.pt) publishes the original checkpoint SHA-256 (checked by script). The model card declares CC BY 4.0; this is not a clearance of all base-model and training-data rights. Only isolated, local, non-commercial research. The third-party .pt checkpoint contains pickle; do not execute in an environment containing credentials. A virtualenv is dependency isolation, not a security sandbox. Use a disposable VM or similarly isolated test machine.

Windows with Python 3.11 installed, from android/road-vision:

    powershell -File scripts/prepare-signs-research.ps1 -ResearchOnly

Then Sync Gradle and Run DEBUG as usual. Optional `-Size 416` for a smaller input. The script downloads and exports real pretrained weights, checks source hash, static input/output, class names and finite CPU outputs, and writes the local config only after successful validation. Existing explicit reviewed Gradle properties have priority. Local research pack is excluded from release assets. Delete sign-model.local.properties to disable it. No weights committed or automatically downloaded in CI. The preparation script has not been executed against the checkpoint here; no Android/QNN test has been run.
