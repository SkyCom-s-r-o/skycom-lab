# AIL Albus – local research pipeline

Source: https://data.ail.sk/dataset-ail-albus/

Cite: Galinski, M., Milesich, T., Janeba, M. et al. Camera and telemetry data from Slovak roads in various light and weather conditions. Scientific Data 11, 1450 (2024). https://doi.org/10.1038/s41597-024-04276-y

The source site and publication describe noncommercial research use but give inconsistent terms for CC BY 4.0 and derivatives. Seek clarification before commercial use or redistribution of data or trained weights. Do not commit the downloaded archives, images, annotations, generated datasets, checkpoints, or exported weights to this public repository. Ultralytics YOLOv8 has separate AGPL-3.0/enterprise licensing; evaluate it separately before distribution or commercial use.

## 1. Browser

1. Download one ZIP recording from the source site and extract it locally.
2. Open https://lab.skycom.sk/road-vision/?v=1.2 in desktop Chrome/Edge.
3. Choose Importovať AIL Albus and select the extracted drive folder, not the entire 96-drive dataset. The browser reads the selected JPGs, sign CSVs, road_lines JSON/JSONL worker logs and telemetry CSV. It does not upload them. ZIP must be extracted first.
4. Use the slider and previous/next buttons to view frames and the source overlays, even without inference. Analyze one frame or start sampled sequential inference (default every 30th frame). The source is nominally 30 fps; no real-time playback is promised. JSON contains per-frame reference and prediction data, and class-agnostic IoU matching at threshold 0.5. This is agreement with the source model, not ground-truth accuracy.
5. The reader expects the documented CSV headers and lane records {frame, detections} with coordinate pairs (or x/y objects); actual archives were not available during development. Unknown layouts may require an adapter.

## 2. Local Python environment (Windows PowerShell)

Clone the repository and open its root. Use Python 3.11 or another version supported by your installed PyTorch and Ultralytics. Install the CUDA PyTorch build compatible with RTX 50-series (Blackwell) following https://pytorch.org/get-started/locally/ ; verify CUDA before training.

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
# Install CUDA-enabled PyTorch using the official selector first.
python -m pip install ultralytics pillow onnx
python -c "import torch; print(torch.cuda.is_available()); print(torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'CPU')"
```

Keep all data and training outputs outside the repository. Download distinct recordings for the train and validation sets. Do not split adjacent frames randomly; even distinct drives of the same route can share signs, so hold out different routes for stronger generalization tests.

```powershell
python road-vision/training/albus.py prepare --train D:/albus/train-drive1 D:/albus/train-drive2 --val D:/albus/val-drive1 --output D:/albus-yolo --stride 10 --confidence 0.6
python road-vision/training/albus.py train --data D:/albus-yolo/data.yaml --device 0 --batch 8 --epochs 50 --project D:/albus-runs
python road-vision/training/albus.py export --weights D:/albus-runs/albus-signs/weights/best.pt
```

Use the actual best.pt path printed by training (Ultralytics may increment the run name). Reduce batch size if VRAM is insufficient. Train starts from pretrained yolov8n.pt; no training was performed as part of this repository change.

The seven source categories are danger, priority road, mandatory, yield, prohibitory, stop, other. If the real CSV uses different names or numeric IDs, inspect the source and pass --class-map mapping.json; unknown classes cause an explicit error rather than a guessed mapping. Remove partial output or choose a new output directory before retrying. The converter uses high-confidence positive pseudo-labels and avoids treating absent detections as verified background. Review labels, add manually annotated negatives and an independent manually checked evaluation set before relying on model quality. It cannot learn exact speed-limit values from these seven broad classes.

## 3. Test trained weights in browser

In Road Vision use Načítať vlastný ONNX and select the exported best.onnx. It is local and not uploaded. The browser supports a fixed FP32 YOLOv8n detection graph with input [1,3,640,640], output [1,11,8400], the seven classes in the exact order above, no embedded NMS. It validates the shape with an initial inference and applies its own letterbox decode and NMS. Shape validation is not semantic validation: use only your matching export. The local model runs on WASM for compatibility and replaces OWL only for sign detection. Disable road markings if you want to test without OWL (the UI checkbox is Vodorovné symboly). Use Späť na OWL to unload the model.

## Status

Browser source syntax and synthetic reader fixture verified (CSV, lane records, telemetry, sorting and IoU). Actual AIL archive import, Python/CUDA training, trained-model browser inference and end-to-end video accuracy remain unverified. No AIL data or model weights are bundled. Not a driving aid.
