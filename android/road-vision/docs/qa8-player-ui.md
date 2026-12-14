# QA8 device acceptance checklist

Run on Galaxy S25 Ultra from Android Studio, with the same local video and QNN backend. No CI required.

- Start playback in the main screen. Select AI or 2D and set speed to 0.5x.
- Enter fullscreen with the expand icon; ensure playback position advances continuously, speed stays 0.5x, mode stays selected. Exit with collapse icon or Android Back.
- Pause, enter/exit fullscreen and rotate device. The video must remain paused at the same position; no decoder recreation during normal layout changes.
- In fullscreen tap the stage to hide/show controls; playback must continue. Exit using Back if controls are hidden.
- Tap square Stop. Video remains loaded, seeks to start, and stays paused. Play restarts the same video.
- Use Close source on main screen; this is the only explicit close action. Verify old image is cleared.
- Open another video while playback is active. Cancel the picker: original video remains loaded. Choose a file: old source is replaced.
- Change a threshold with paused video in main screen; verify refreshed AI frame and unchanged position.
- Toggle diagnostics in settings. Check top and bottom overlays in both layouts; screenshot in both states. The saved PNG must appear in Pictures/SKYCOM Road Vision and contain only the displayed media stage, including enabled diagnostics.
- Switch RAW/AI/2D explicitly; fullscreen transitions must not implicitly switch the selected mode. RAW replay must not present stale inference timings as current.
- Verify light/dark system theme, Material You dynamic color on supported devices, portrait and landscape, safe system-bar insets, TalkBack descriptions and touch targets.
- Confirm CameraX, sign model import, detection logs, OCR consent and CSV still work.

Source-level review is not an Android instrumentation test. The tests above remain to be executed on hardware.
