# SKYCOM Lab

Static GitHub Pages site.

## Deployment

1. In repository Settings > Pages, choose Deploy from a branch, main, / (root).
2. Verify skycom.sk ownership in the GitHub organization settings (Pages).
3. In repository Settings > Pages set the custom domain to lab.skycom.sk.
4. Configure DNS: CNAME lab -> skycom-s-r-o.github.io.
5. After DNS validation and certificate provisioning, enable Enforce HTTPS.

The repository is private; GitHub Pages availability depends on the organization's GitHub plan. The published site is normally public even when its source repository is private. No DNS or visibility changes are made by this commit.

## Face tracking

Open /face-tracking/. The model runs locally in the browser; the model and JavaScript library load from Google and jsDelivr. Camera requires a secure context. Facial expressions are heuristic estimates, not actual emotions.


## Road Vision

Open /road-vision/. Experimental on-device computer vision for recorded video or live camera. No backend, uploaded footage, or API key. Use stationary testing or a passenger; not a driving aid.

- YOLOP, official pretrained BDD100K ONNX checkpoint: https://github.com/hustvl/YOLOP (MIT). RGB, 640×640 letterbox, ImageNet normalization; binary lane and drivable-area masks.
- OWLv2, converted Google pretrained open-vocabulary detector: https://huggingface.co/onnx-community/owlv2-base-patch16-ONNX ; upstream https://huggingface.co/google/owlv2-base-patch16 . Text prompts for traffic signs, speed-sign candidates, painted arrows, crosswalks, transverse markings and other symbols. Not a dedicated Slovak sign classifier; no verified numeric speed recognition or solid/dashed-line classification.
- ONNX Runtime Web 1.22.0 and Transformers.js 3.8.1; model files are fetched directly from upstream hosts, not vendored here. OWLv2 quantized download is approximately 163 MB; GPU FP16 approximately 307 MB. Actual cache behavior and GPU support depend on the browser.
- CPU/WASM fallback; mobile defaults to CPU. First-frame time includes model initialization. The canvas displays the exact analyzed frame, not stale overlays on current video.
- Test one model at a time, then combine. Use local MP4/H.264 or WebM, or camera over HTTPS. Single-frame mode, continuous sampled frames, pause, threshold control, and JSON export included.
- Static syntax and repository read-back verified. End-to-end inference, browser CDN compatibility, accuracy, and performance remain to be tested on a real road video. Not certified ADAS.
