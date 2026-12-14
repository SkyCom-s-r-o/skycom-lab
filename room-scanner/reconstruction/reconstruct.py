#!/usr/bin/env python3
"""Reconstruct a real capture using COLMAP and gsplat v1.5.3. No cloud."""
import argparse
import json
import math
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import struct
import subprocess
import sys
import zipfile

def run(args, cwd=None, env=None):
    cmd = [str(x) for x in args]
    print("+", subprocess.list2cmdline(cmd), flush=True)
    subprocess.run(cmd, check=True, cwd=cwd, env=env)

def extract_capture(archive, output):
    with zipfile.ZipFile(archive) as z:
        names = z.namelist()
        if len(set(names)) != len(names):
            raise ValueError("Duplicate ZIP entries")
        info = z.getinfo("capture.json")
        if info.file_size > 4_000_000:
            raise ValueError("Manifest too large")
        manifest = json.loads(z.read(info))
        frames = manifest.get("frames")
        if manifest.get("version") != 1 or not isinstance(frames, list) or not 20 <= len(frames) <= 240 or manifest.get("photoCount") != len(frames):
            raise ValueError("Expected 20–240 photos from Room Scanner v1")
        files = [f["file"] for f in frames]
        if len(set(files)) != len(files) or any(not re.fullmatch(r"images/frame_\d{5}\.jpg", n) for n in files):
            raise ValueError("Invalid image paths")
        total = sum(z.getinfo(n).file_size for n in files)
        if total > 120 * 1024**2:
            raise ValueError("Capture exceeds 120 MiB")
        output.mkdir(parents=True, exist_ok=False)
        (output / "images").mkdir()
        for name in files:
            entry = z.getinfo(name)
            with z.open(entry) as src, (output / name).open("wb") as dst:
                shutil.copyfileobj(src, dst)
        (output / "capture.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return len(files)

def count_bin(path):
    with path.open("rb") as f:
        return struct.unpack("<Q", f.read(8))[0]

def choose_model(sparse, photo_count, min_ratio):
    models = [(count_bin(p / "images.bin"), p) for p in sparse.iterdir()
              if p.is_dir() and (p / "images.bin").is_file() and (p / "points3D.bin").is_file()]
    if not models:
        raise RuntimeError("COLMAP did not reconstruct any connected component.")
    n, best = max(models, key=lambda x: x[0])
    points = count_bin(best / "points3D.bin")
    print(f"Registered {n}/{photo_count}; sparse points {points}", flush=True)
    if n < max(20, math.ceil(photo_count * min_ratio)) or points < 100:
        raise RuntimeError("Insufficient registered views/points. Capture more overlapping, sharp images with translation.")
    return best, n, points

def check_cuda():
    import torch
    if not torch.cuda.is_available():
        raise RuntimeError("CUDA unavailable. Activate the Blackwell-compatible environment.")
    name = torch.cuda.get_device_name(0)
    capability = torch.cuda.get_device_capability(0)
    print("GPU:", name, "capability:", capability, "torch:", torch.__version__, "CUDA:", torch.version.cuda)
    if capability >= (12, 0) and tuple(map(int, (torch.version.cuda or "0.0").split(".")[:2])) < (12, 8):
        raise RuntimeError("Blackwell needs CUDA 12.8+ for this setup")
    # Exercise an actual CUDA operation and gsplat rasterization before SfM.
    from gsplat import rasterization
    dev = "cuda:0"
    means = torch.tensor([[0., 0., 2.]], device=dev)
    quats = torch.tensor([[1., 0., 0., 0.]], device=dev)
    scales = torch.full((1, 3), .1, device=dev)
    opacities = torch.tensor([.8], device=dev)
    colors = torch.tensor([[.4, .5, .6]], device=dev)
    view = torch.eye(4, device=dev)[None]
    K = torch.tensor([[[30.,0.,16.],[0.,30.,16.],[0.,0.,1.]]], device=dev)
    rgb, alpha, _ = rasterization(means, quats, scales, opacities, colors, view, K, 32, 32, packed=True)
    torch.cuda.synchronize()
    if not torch.isfinite(rgb).all().item() or alpha.max().item() <= 0:
        raise RuntimeError("gsplat CUDA smoke test failed")
    print("CUDA/gsplat smoke test passed. Test tensors are not used in reconstruction.", flush=True)

def gpu_option(colmap, command, names, use_gpu):
    res = subprocess.run([colmap, command, "-h"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    for name in names:
        if name in res.stdout:
            return [name, "1" if use_gpu else "0"]
    raise RuntimeError("Unsupported COLMAP CLI: no GPU option for " + command)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("capture", type=Path)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--gsplat-repo", type=Path, required=True)
    p.add_argument("--colmap", default="colmap")
    p.add_argument("--steps", type=int, default=7000)
    p.add_argument("--max-image-size", type=int, default=1000)
    p.add_argument("--min-registered", type=float, default=.65)
    p.add_argument("--colmap-gpu", action="store_true")
    p.add_argument("--skip-cuda-check", action="store_true", help="Skip only the CUDA smoke test; training still requires CUDA.")
    a = p.parse_args()
    if a.steps < 1000 or a.max_image_size < 320 or not 0 < a.min_registered <= 1:
        p.error("Invalid reconstruction settings")
    out = a.out.resolve()
    repo = a.gsplat_repo.resolve()
    trainer = repo / "examples" / "simple_trainer.py"
    if out.exists():
        p.error("Output must be a new directory (avoid mixing stale results)")
    if not trainer.is_file():
        p.error("gsplat examples/simple_trainer.py not found")
    if not a.capture.is_file():
        p.error("Capture ZIP not found")
    if not a.skip_cuda_check:
        check_cuda()
    n = extract_capture(a.capture.resolve(), out)
    db, images, sparse, dataset = out/"database.db", out/"images", out/"sparse_raw", out/"dataset"
    sparse.mkdir()
    feature = gpu_option(a.colmap, "feature_extractor", ["--FeatureExtraction.use_gpu", "--SiftExtraction.use_gpu"], a.colmap_gpu)
    match = gpu_option(a.colmap, "exhaustive_matcher", ["--FeatureMatching.use_gpu", "--SiftMatching.use_gpu"], a.colmap_gpu)
    run([a.colmap, "feature_extractor", "--database_path", db, "--image_path", images,
         "--ImageReader.camera_model", "SIMPLE_RADIAL", *feature])
    run([a.colmap, "exhaustive_matcher", "--database_path", db, *match])
    run([a.colmap, "mapper", "--database_path", db, "--image_path", images, "--output_path", sparse])
    best, registered, points = choose_model(sparse, n, a.min_registered)
    run([a.colmap, "image_undistorter", "--image_path", images, "--input_path", best,
         "--output_path", dataset, "--output_type", "COLMAP", "--max_image_size", a.max_image_size])
    # COLMAP writes sparse/{cameras,images,points3D}.bin; gsplat accepts this.
    if not (dataset/"sparse"/"images.bin").exists() and not (dataset/"sparse"/"0"/"images.bin").exists():
        raise RuntimeError("Undistorted COLMAP dataset missing sparse model")
    results = out/"training"
    env = os.environ.copy()
    env["CUDA_VISIBLE_DEVICES"] = env.get("CUDA_VISIBLE_DEVICES", "0")
    run([sys.executable, trainer, "default", "--data-dir", dataset, "--data-factor", 1,
         "--result-dir", results, "--max-steps", a.steps, "--eval-steps", a.steps,
         "--save-steps", a.steps, "--ply-steps", a.steps, "--save-ply", "--disable-viewer",
         "--disable-video", "--packed", "--sh-degree", 2, "--strategy.refine-stop-iter", min(5000,a.steps-1)],
        cwd=trainer.parent, env=env)
    ply = results/"ply"/f"point_cloud_{a.steps-1}.ply"
    if not ply.is_file():
        raise RuntimeError("No final trained Gaussian PLY produced")
    with ply.open("rb") as f:
        header = f.read(65536).split(b"end_header")[0]
    if not all(k in header for k in (b"f_dc_0", b"opacity", b"scale_0", b"rot_0")):
        raise RuntimeError("Output is not standard Gaussian PLY")
    final = out/"room.ply"
    shutil.copyfile(ply, final)
    (out/"result.json").write_text(json.dumps({"photos":n,"registered":registered,"sparsePoints":points,
        "trainingSteps":a.steps,"output":final.name,"bytes":final.stat().st_size,
        "poseSource":"COLMAP SfM, not AR poses","scale":"normalized SfM, not metric"},indent=2), encoding="utf-8")
    print("DONE:",final,flush=True)

if __name__ == "__main__":
    main()
