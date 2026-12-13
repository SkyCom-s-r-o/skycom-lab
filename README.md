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
