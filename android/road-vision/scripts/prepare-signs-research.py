#!/usr/bin/env python3
"""Prepare a local DEBUG-only StreetSignSense model. Never run automatically in Gradle/CI."""
import argparse
import ast
import hashlib
import json
import os
from pathlib import Path
import shutil
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".sign-models"
REPO = "AlessandroFerrante/StreetSignSenseY12n"
REVISION = "01ea831ba91825bbc8c725ef7bb730e15de34fe4"
FILENAME = "streetsignsense-yolo12n.pt"
EXPECTED_SHA = "04ef39e2befa4e566cc99c394f58a9ff6b32c457869f5641e73e9ae8e41690c5"
URL = f"https://huggingface.co/{REPO}/resolve/{REVISION}/{FILENAME}"

def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def download(path):
    if path.is_file() and sha256(path) == EXPECTED_SHA:
        return
    temp = path.with_suffix(".download")
    try:
        with urllib.request.urlopen(URL, timeout=120) as response, temp.open("wb") as out:
            total = 0
            while chunk := response.read(1024 * 1024):
                total += len(chunk)
                if total > 12 * 1024 * 1024:
                    raise RuntimeError("Unexpected checkpoint size")
                out.write(chunk)
        if sha256(temp) != EXPECTED_SHA:
            raise RuntimeError("Source checkpoint SHA-256 mismatch")
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)

def validate(path, size):
    import numpy as np
    import onnx
    import onnxruntime as ort
    from onnx import TensorProto
    graph = onnx.load(str(path), load_external_data=False)
    onnx.checker.check_model(graph)
    if any(t.data_location == TensorProto.EXTERNAL for t in graph.graph.initializer):
        raise RuntimeError("External tensor data is unsupported")
    metadata = {p.key: p.value for p in graph.metadata_props}
    names = ast.literal_eval(metadata.get("names", "{}"))
    if not isinstance(names, dict) or set(map(int, names)) != set(range(63)) or not all(isinstance(v, str) and v.strip() and "'" not in v and '"' not in v for v in names.values()):
        raise RuntimeError("Expected complete metadata names for 63 classes")
    session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    inputs, outputs = session.get_inputs(), session.get_outputs()
    if len(inputs) != 1 or inputs[0].shape != [1, 3, size, size] or inputs[0].type != "tensor(float)":
        raise RuntimeError("Wrong input contract")
    if len(outputs) != 1 or outputs[0].type != "tensor(float)":
        raise RuntimeError("Wrong output contract")
    shape = outputs[0].shape
    if len(shape) != 3 or shape[:2] != [1, 67] or not isinstance(shape[2], int) or not 67 < shape[2] <= 100000:
        raise RuntimeError(f"Wrong YOLO output shape: {shape}")
    y = session.run(None, {inputs[0].name: np.zeros((1, 3, size, size), dtype=np.float32)})[0]
    if list(y.shape) != shape or not np.isfinite(y).all() or np.min(y[:,4:,:]) < -1e-5 or np.max(y[:,4:,:]) > 1.00001:
        raise RuntimeError("Invalid smoke-test output")
    return {"input": inputs[0].shape, "output": shape, "names": names, "onnxruntime": ort.__version__}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--accept-research-model", action="store_true", help="I accept local non-commercial research only; third-party PyTorch pickle may execute code. Run isolated without secrets.")
    parser.add_argument("--size", type=int, choices=[416, 640], default=640)
    args = parser.parse_args()
    if not args.accept_research_model:
        parser.error("Explicit local research/pickle acknowledgement required. No redistribution or production use.")
    CACHE.mkdir(exist_ok=True)
    os.environ.setdefault("YOLO_CONFIG_DIR", str(CACHE / "ultralytics"))
    # Do not silently use arbitrary checkpoint content. Hash is the publisher's SHA-256.
    pt = CACHE / FILENAME
    download(pt)
    from ultralytics import YOLO, __version__ as ultralytics_version
    model = YOLO(str(pt), task="detect")
    exported = Path(model.export(format="onnx", imgsz=args.size, batch=1, dynamic=False, half=False, nms=False, opset=17, simplify=False, device="cpu"))
    info = validate(exported, args.size)
    digest = sha256(exported)
    dest = CACHE / f"signs-{digest}.onnx"
    if exported.resolve() != dest.resolve():
        shutil.copyfile(exported, dest)
    notice = CACHE / "NOTICE.txt"
    notice.write_text(f"""StreetSignSense YOLO12n — Alessandro Ferrante
Source: https://huggingface.co/{REPO}
Revision: {REVISION}
Original SHA-256: {EXPECTED_SHA}
Model card declares CC BY 4.0: https://creativecommons.org/licenses/by/4.0/
Base Ultralytics YOLO terms: https://www.ultralytics.com/license
Dataset: https://huggingface.co/datasets/AlessandroFerrante/StreetSignSet
Dataset provenance and full distribution rights not verified.
Local non-commercial research DEBUG APK only. Do not redistribute. Not for ADAS.
Conversion: Ultralytics {ultralytics_version}, FP32 ONNX opset 17, {args.size}x{args.size}, no NMS.
ONNX SHA-256: {digest}
""", encoding="utf-8")
    (CACHE / "validation.json").write_text(json.dumps(info, indent=2, ensure_ascii=False), encoding="utf-8")
    config = ROOT / "sign-model.local.properties"
    temp = config.with_suffix(".tmp")
    temp.write_text("researchOnly=true\n" +
                    f"roadVisionSignsModel={dest.relative_to(ROOT).as_posix()}\n" +
                    f"roadVisionSignsSha256={digest}\n" +
                    f"roadVisionSignsNotice={notice.relative_to(ROOT).as_posix()}\n", encoding="ascii")
    temp.replace(config)
    print(f"Validated {info['output']} — 63 classes. Local debug configuration written.")
    print("Sync Gradle and Run in Android Studio. No manual phone import required.")
    print("Blank-image CPU smoke test is not a real-world accuracy or QNN test.")

if __name__ == "__main__":
    main()
