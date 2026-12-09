# Stage 10 · Demo and release preparation

The JavaFX shell keeps live capture, direct EAR alerts and the experimental fatigue assessment in the existing dashboard. Session history, Research and evaluation, and About have dedicated tabs. Navigation keeps one capture worker. Settings remain adjacent to the live preview. Guidance covers first capture, calibration, model setup, camera permission and indicator interpretation. Keyboard-selectable controls expose historical chart samples and event details.

The Apple Silicon packaging script builds a local app image with a JDK 25 runtime, pinned arm64 native libraries, icon and camera purpose string. The compiled application is version `1.0.0-SNAPSHOT`. Download models separately to the per-user application data directory. [Build, install and verify](../packaging.md)

## Record a demonstration

Use an authorized local clip and remain seated and stationary throughout the live portion. Set up and checksum-verify the models before recording. For a repeatable fallback, the evaluation script can generate a procedural clip. Identify it aloud as synthetic. It demonstrates decode, model invocation, unavailable tracking, replay and session history. Use stationary live or scripted human observations to show blinks, yawn and nod detections.

1. Launch DriverAlert from Maven or the local bundle. Open About to show the version and project credits, then return to Live monitoring.
2. Start the webcam. Show the preview with landmarks and the EAR readout. Explain that eye or pose indicators can become unavailable.
3. Click **Calibrate** with naturally open eyes and even lighting. Wait for the result. Expand **Head pose** and calibrate neutral while facing the camera.
4. Blink naturally. While seated, demonstrate the EAR caution or warning with a stationary closure and then reopen your eyes. Show warning count and rolling closure. Keep audio optional and at a comfortable volume.
5. Enable mouth landmarks if helpful. Demonstrate a potential yawn, then show neutral-relative pitch, yaw and roll and attempt a small controlled nod. Use actual observed counts.
6. Open **Fatigue assessment**. Allow the valid evidence window to fill, then explain the available indicator weight, partial range, score and contribution breakdown. Demonstrate that direct EAR warnings have independent precedence.
7. Stop. Open a local recording and use **Play video**. Let it finish or use Stop. Open **Last summary** to review real session measurements.
8. Open **Session history**, save the latest session, inspect Timeline and Charts, and choose an event category. Select two saved sessions to compare if time permits.
9. Export the complete session JSON or printable HTML from the chooser. Open the exported file locally after checking what it contains.

If a calibration does not satisfy coverage or samples, show its actual outcome and retry with adequate light and frame rate. Use the prerecorded fallback when hardware access fails. Show unavailable evidence as displayed rather than scripting values. [Desktop and hardware acceptance](../testing.md#stages-810-verification)
