"""AIL Albus local research pipeline. No downloading or uploading of data.
Original automatic annotations are pseudo-labels, not ground truth.
Galinski et al., Scientific Data 11, 1450 (2024), doi:10.1038/s41597-024-04276-y.
"""
import argparse
import csv
import json
import math
import shutil
from pathlib import Path

CLASSES = ["danger", "priority road", "mandatory", "yield", "prohibitory", "stop", "other"]
FIELDS = {"frame", "sign_class", "sign_confidence", "sign_x1", "sign_y1", "sign_x2", "sign_y2"}

def read_rows(p):
    with p.open(encoding="utf-8-sig", newline="") as f:
        header = f.readline()
        f.seek(0)
        reader = csv.DictReader(f, delimiter=";" if ";" in header else ",")
        if not FIELDS.issubset(reader.fieldnames or []):
            return
        yield from reader

def prepare(args):
    from PIL import Image
    out = args.output.resolve()
    if out.exists():
        raise SystemExit("Output already exists; choose a fresh directory.")
    train = [p.resolve() for p in args.train]
    val = [p.resolve() for p in args.val]
    all_drives = train + val
    if len(set(all_drives)) != len(all_drives) or any(a in b.parents or b in a.parents for i,a in enumerate(all_drives) for b in all_drives[i+1:]):
        raise SystemExit("Use separate, non-overlapping drive folders for train and validation.")
    if any(not p.is_dir() for p in all_drives):
        raise SystemExit("A drive folder does not exist.")
    mapping = {c:c for c in CLASSES}
    if args.class_map:
        mapping.update({str(k).strip().lower():v for k,v in json.loads(args.class_map.read_text(encoding="utf-8")).items()})
    if any(v not in CLASSES for v in mapping.values()):
        raise SystemExit("Class map values must be one of: "+str(CLASSES))
    counts = {}
    unknown = set()
    for split, drives in (("train",train),("val",val)):
        for kind in ("images","labels"):
            (out/kind/split).mkdir(parents=True,exist_ok=True)
        counts[split] = 0
        for drive_no, drive in enumerate(drives):
            imgs = {}
            for p in drive.rglob("*"):
                if p.is_file() and p.suffix.lower() in (".jpg",".jpeg"):
                    if p.name in imgs:
                        raise SystemExit("Duplicate frame names in drive: "+str(drive))
                    imgs[p.name] = p
            rows = {}
            for p in drive.rglob("*.csv"):
                for r in read_rows(p):
                    frame = r["frame"].strip().replace("\\","/").split("/")[-1]
                    raw = r["sign_class"].strip().lower()
                    if not raw:
                        continue
                    if raw not in mapping:
                        unknown.add(raw)
                        continue
                    try:
                        score = float(r["sign_confidence"])
                        box = [float(r[k]) for k in ("sign_x1","sign_y1","sign_x2","sign_y2")]
                    except (ValueError,TypeError):
                        continue
                    if not math.isfinite(score) or not 0 <= score <= 1 or score < args.confidence or not all(math.isfinite(x) for x in box):
                        continue
                    rows.setdefault(frame,[]).append((CLASSES.index(mapping[raw]),box))
            if unknown:
                raise SystemExit("Unknown sign_class values: "+str(sorted(unknown))+". Supply --class-map JSON based on the actual dataset; do not guess numeric IDs. Delete incomplete output before retry.")
            if not rows:
                raise SystemExit("No usable sign annotations found in "+str(drive))
            for ix,name in enumerate(sorted(imgs)):
                if ix % args.stride or name not in rows:
                    continue
                p = imgs[name]
                with Image.open(p) as image:
                    w,h = image.size
                lines = []
                for cls,(x1,y1,x2,y2) in rows[name]:
                    x1,x2 = max(0,min(w,x1)),max(0,min(w,x2))
                    y1,y2 = max(0,min(h,y1)),max(0,min(h,y2))
                    if x2<=x1 or y2<=y1:
                        continue
                    lines.append(f"{cls} {(x1+x2)/(2*w):.8f} {(y1+y2)/(2*h):.8f} {(x2-x1)/w:.8f} {(y2-y1)/h:.8f}")
                if not lines:
                    continue
                stem=f"{drive_no:03d}_{ix:07d}"
                shutil.copyfile(p,out/"images"/split/(stem+".jpg"))
                (out/"labels"/split/(stem+".txt")).write_text("\n".join(sorted(set(lines)))+"\n",encoding="utf-8")
                counts[split]+=1
    if not all(counts.values()):
        raise SystemExit("Empty train or validation split. Choose additional drives or reduce stride.")
    # JSON is a valid YAML subset; avoids platform-specific path escaping.
    (out/"data.yaml").write_text(json.dumps({"path":out.as_posix(),"train":"images/train","val":"images/val","names":CLASSES},indent=2),encoding="utf-8")
    (out/"provenance.json").write_text(json.dumps({"source":"AIL Albus","citation":"https://doi.org/10.1038/s41597-024-04276-y","pseudo_labels":True,"train":[str(p) for p in train],"val":[str(p) for p in val],"stride":args.stride,"min_confidence":args.confidence,"counts":counts},indent=2),encoding="utf-8")
    print(counts, out/"data.yaml")

def train_model(args):
    from ultralytics import YOLO
    import torch
    if args.device != "cpu" and not torch.cuda.is_available():
        raise SystemExit("CUDA unavailable; install a compatible CUDA PyTorch build or pass --device cpu.")
    model = YOLO("yolov8n.pt")
    result = model.train(data=str(args.data.resolve()),epochs=args.epochs,imgsz=640,batch=args.batch,device=args.device,workers=args.workers,project=str(args.project),name="albus-signs",seed=42,amp=args.device!="cpu")
    print("Train completed. Best weights:", Path(result.save_dir)/"weights"/"best.pt")

def export_model(args):
    from ultralytics import YOLO
    model=YOLO(str(args.weights))
    actual=[model.names[i] for i in range(len(model.names))]
    if actual!=CLASSES:
        raise SystemExit("Unexpected class order: "+str(actual))
    p=model.export(format="onnx",imgsz=640,batch=1,dynamic=False,simplify=False,opset=17,nms=False,half=False,device="cpu")
    print("Local browser model:",p)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest="cmd",required=True)
    p=sub.add_parser("prepare")
    p.add_argument("--train",nargs="+",type=Path,required=True)
    p.add_argument("--val",nargs="+",type=Path,required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--class-map",type=Path)
    p.add_argument("--stride",type=int,default=10)
    p.add_argument("--confidence",type=float,default=.6)
    p.set_defaults(fn=prepare)
    p=sub.add_parser("train")
    p.add_argument("--data",type=Path,required=True)
    p.add_argument("--epochs",type=int,default=50)
    p.add_argument("--batch",type=int,default=8)
    p.add_argument("--workers",type=int,default=2)
    p.add_argument("--device",default="0")
    p.add_argument("--project",type=Path,default=Path("runs"))
    p.set_defaults(fn=train_model)
    p=sub.add_parser("export")
    p.add_argument("--weights",type=Path,required=True)
    p.set_defaults(fn=export_model)
    a=parser.parse_args()
    if a.cmd=="prepare" and (a.stride<1 or not 0<=a.confidence<=1):
        parser.error("stride >= 1 and confidence in [0,1] required")
    a.fn(a)
if __name__=="__main__":
    main()
