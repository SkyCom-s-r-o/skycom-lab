# Room 3D Scanner – local reconstruction on Blackhole

This workflow produces real Gaussian splats from real photos. It does not generate a scene from a text prompt or interpolate fake geometry. The browser does not train the model.

## Capture

Open https://lab.skycom.sk/room-scanner/ directly in Android Chrome. Start **AR sken s polohou** to request immersive-ar, camera-access and dom-overlay. If the device rejects raw camera access or the image is unreadable, end AR and use **Klasická kamera** or import JPEG/PNG/WebP photos. Normal mode does not estimate AR poses. Both modes export the same capture ZIP.

Use one rear lens, no zoom, static objects, even lighting, walk with translation rather than turning in one place. Capture 80–150 sharp images, 60–80% visual overlap as a rule of thumb. Include ceiling/floor and corners from different positions. Avoid mirrors, repetitive blank walls, glass and moving people. AR auto capture requires ~15 cm translation OR ~12° change from the last saved view, and the selected interval. Regular camera captures at the interval without pose filtering. Coverage counts heading sectors and camera position cells per AR group; it is not measured surface coverage. It does not measure optical overlap. The app rejects black/nearly uniform frames, not all blur. Check thumbnails.

Photos are encoded to JPEG at up to 1600 px longest side, with a 240-image / 120 MiB cap. ZIP contains images/frame_NNNNN.jpg and capture.json. AR matrices are in WebXR local metres, column-major, camera -Z forward, +Y up, with separate group identifiers after tracking resets. No fake poses for ordinary photos. AR camera texture orientation and alignment need device validation. The reconstruction currently estimates poses independently from the photographs using COLMAP, **not** from AR matrices. Export before closing/reloading; browser capture is held in memory.

## 1. Windows host with RTX 5060 8 GB

Recommended environment: WSL2 Ubuntu 22.04 (Python 3.10). Install/update the Windows NVIDIA driver with WSL CUDA support. In WSL install CUDA Toolkit 12.8 (toolkit only, do not install a Linux NVIDIA display driver), following:
- https://docs.nvidia.com/cuda/wsl-user-guide/
- https://developer.nvidia.com/cuda-downloads

Check `nvidia-smi` and `nvcc --version`. WSL needs the CUDA compiler because gsplat and fused-ssim may compile kernels locally. Use a Linux filesystem directory (e.g. ~/room-work) for training; copy the capture ZIP from Windows there. This is a recommended starting environment, **not an installation tested on your Blackhole**.

```bash
sudo apt update
sudo apt install -y git build-essential python3-venv python3-dev colmap ffmpeg libgl1 libglib2.0-0
mkdir -p ~/room-work
cd ~/room-work
python3 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip setuptools wheel ninja
# CUDA 12.8 / Blackwell-compatible PyTorch wheel, not the older Nerfstudio default.
pip install torch==2.7.1 torchvision==0.22.1 --index-url https://download.pytorch.org/whl/cu128
export CUDA_HOME=/usr/local/cuda-12.8
export PATH="$CUDA_HOME/bin:$PATH"
export TORCH_CUDA_ARCH_LIST=12.0
export MAX_JOBS=2
git clone --branch v1.5.3 --depth 1 https://github.com/nerfstudio-project/gsplat.git
pip install gsplat==1.5.3
# Some pinned upstream example dependencies compile CUDA extensions.
pip install --no-build-isolation -r gsplat/examples/requirements.txt
git clone https://github.com/SkyCom-s-r-o/skycom-lab.git
```

If packages fail to build, do not downgrade to CUDA 11.8 or an older non-Blackwell torch wheel. Inspect the error and the upstream gsplat install guide. v1.5.3 is pinned to match the verified CLI; its source build on this exact GPU is not guaranteed. If the driver, toolchain or upstream versions change, validate the environment and trainer flags before changing the pinned versions. A current gsplat source checkout with Blackwell improvements may be needed if v1.5.3 fails.

## 2. Run the reconstruction

```bash
cd ~/room-work
source .venv/bin/activate
export CUDA_HOME=/usr/local/cuda-12.8
export PATH="$CUDA_HOME/bin:$PATH"
export TORCH_CUDA_ARCH_LIST=12.0
export MAX_JOBS=2
python skycom-lab/room-scanner/reconstruction/reconstruct.py \
  ./skycom-room-capture.zip --out ./room-result \
  --gsplat-repo ./gsplat --steps 7000 --max-image-size 1000
```

Replace the ZIP filename with the actual name. Output folder must not exist. Script runs real CUDA rasterization smoke test, validates manifest, extracts only explicitly listed safe image paths, runs COLMAP feature extraction / exhaustive matching / mapper, selects the largest connected model, requires at least 20 registered images and 65% registration (plus at least 100 sparse points), undistorts images and trains gsplat. The CUDA smoke test uses a tiny test tensor **only** for GPU verification; no test geometry enters the result. COLMAP uses CPU by default to avoid CUDA issues in distro packages; optional --colmap-gpu requires CUDA-enabled COLMAP. gsplat uses GPU for training.

Default 7000 steps / 1000 px / SH degree 2 / packed rasterization is a starting point for 8 GB VRAM, not a memory guarantee. For CUDA OOM use a fresh output directory and --max-image-size 640 --steps 4000; gaussian count can still increase enough to exhaust VRAM. More steps and images may improve quality but also increase memory. No CPU trainer fallback. If SfM cannot register enough images, capture again. The script does not use arbitrary disconnected models or manufacture a result.

Final file: room-result/room.ply (standard trained Gaussian PLY). result.json describes photo counts, registered views, sparse points and training parameters. A Gaussian PLY can be large; use a smaller capture or external SPZ compression if mobile viewer exceeds its 300 MiB input cap. No upload to GitHub or external service is needed. Retain the output directory for inspection and original ZIP for retries. Training uses normalised SfM coordinates, not metric scale.

## 3. Open the model

In Room 3D Scanner select **Otvoriť Gaussian PLY / SPLAT / SPZ**, select room.ply from disk. Spark 2.1.0 / Three.js r180 use WebGL2 and render real Gaussian splats. No demo model or point-cloud approximation. Standard uncompressed Gaussian PLY is checked for Gaussian attributes; compressed PLY is intentionally not accepted by the current validation. SPLAT, KSPLAT and SPZ are handled by Spark. Orbit around the model or use Prechádzka, mouse/touch drag and WASD or touch directional buttons. The initial walk position is the bounding box centre, not a known camera pose; use arrows or orbit to reposition. Rotate 90° around X if the model appears sideways. No collision geometry, no metric floor plan, no export to mesh. Gaussian splats are a view-dependent radiance representation; novel viewpoints outside the capture may have artifacts.

## Verification and status

Source syntax, static UI IDs and repository read-back verified. Real device raw-camera capture, texture orientation, actual ZIP download in Android Chrome, Spark decoding/rendering and the local CUDA/COLMAP training are **not physically tested**. No actual room model has been trained or bundled. A real capture and local execution are required.

Upstream:
- https://immersive-web.github.io/raw-camera-access/
- https://colmap.github.io/cli.html
- https://github.com/nerfstudio-project/gsplat/tree/v1.5.3
- https://docs.gsplat.studio/main/examples/colmap.html
- https://sparkjs.dev/docs/splat-mesh/
