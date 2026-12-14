# SKYCOM Spatial Scanner v1.0

Live AR spatial mapping from **actual WebXR CPU depth data**, with ARCore tracking on compatible Android Chrome devices and Three.js r180. No model downloads, synthesized depth, camera video upload, backend or API key. Three.js is fetched from jsDelivr.

## Start on Galaxy S25 Ultra

1. Open https://lab.skycom.sk/spatial-scanner/ directly in Chrome (HTTPS), not an embedded app browser.
2. Install/update Google Play Services for AR and Chrome. Allow camera/AR access when prompted.
3. Compatibility check verifies immersive-ar, not depth itself. Start a new AR scan: the session requires local reference space, CPU depth-sensing and DOM overlay. If unavailable, the UI reports the error and does not create simulated data.
4. Move slowly sideways around textured, well-lit surfaces. Avoid glass, mirrors, fast rotation, moving people and low light. The AR view overlays teal surface points at tracked world positions.
5. Pause/resume acquisition within the same session, or finish and inspect the accumulated map in the 3D viewer. Orbit, zoom, fit and show/hide the tracked camera path. Export binary little-endian PLY (XYZ float32, metres).
6. A new AR session starts a different local coordinate system and replaces the old scan after confirmation. Export first. If XR resets the reference space during a scan, acquisition ends rather than mixing incompatible coordinate frames. There is no cross-session relocalization or persistent storage yet.

## Implementation

- `XRFrame.getDepthInformation(view)` / `XRCPUDepthInformation.getDepthInMeters(u,v)`: view-normalized coordinates, top-left origin, depth buffer transform applied by API.
- Invert the matching projection, scale the ray by axial depth in metres (not Euclidean distance), then apply the sensor/view pose in the local reference space. Zero, invalid and out-of-range values are discarded. Emulated positions and unavailable poses are rejected.
- Three.js Points uses a preallocated Float32Array and partial buffer updates. Voxel hash keeps the first measured point per cell. Default 5 cm, 1,500 samples per 180 ms, 0.25–5 m axial range. Max 200,000 points; scan pauses at cap. Sampling rate is a target, not a measured device FPS.
- 3D preview uses OrbitControls; camera path records sampled valid tracking positions at >=5 cm intervals (cap 10,000). The displayed path length is approximate and does not include movements made while acquisition is paused unless the endpoints are joined on resume.
- AR point color is a display color only; PLY contains XYZ, no invented RGB, mesh or texture. Grid/axes are preview aids, not scan data. No occlusion, loop-closure correction, mesh reconstruction, semantic labeling or surveying accuracy guarantees.
- Data stays in memory until explicitly exported or discarded. No cloud synchronization.

## Verification

Pure geometry, voxel handling and binary PLY structure tested with synthetic unit-test inputs; synthetic data is **not** used by the app. Static JavaScript syntax and element IDs checked. Real AR session, depth data availability, pose accuracy and performance require physical-device testing. PC browsers without immersive AR can load the interface but cannot capture a scan.

Official references:
- https://www.w3.org/TR/webxr-depth-sensing-1/
- https://developer.mozilla.org/en-US/docs/Web/API/XRCPUDepthInformation/getDepthInMeters
- https://developers.google.com/ar/develop/webxr/arcore-comparison
- https://developers.google.com/ar/devices (Galaxy S25 Ultra is Depth API supported)
- https://threejs.org/docs/#api/en/renderers/webxr/WebXRManager
