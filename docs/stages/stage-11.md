# Stage 11 · Local vision providers

DriverAlert can use **YuNet / Face Mesh V2** or **Haar / LBF**. Open **Settings → Vision and distraction… → Vision** while stopped. Auto first tries the verified modern pair. Select Legacy to require Haar/LBF, or Modern to try the modern pair explicitly. Failed modern initialization falls back to verified Haar/LBF and publishes a reason. If both fail, startup reports the legacy failure and the logs retain the modern cause. Model indicators distinguish installed files from the active provider.

| Model | Pinned artifact | License | Runtime |
| --- | --- | --- | --- |
| YuNet | OpenCV Zoo `2023mar`, commit `f12e127` | MIT | OpenCV 4.11 FaceDetectorYN |
| Face Mesh V2 | Google Face Landmarker float16 bundle v1, ONNX conversion revision `575c338` | Apache 2.0 | ONNX Runtime Java 1.23.2 CPU |
| Haar/LBF | Existing verified weights | Existing notices | OpenCV 4.11 |

[YuNet model and license](https://github.com/opencv/opencv_zoo/tree/f12e12798e8314f7c074a6656816c048dcc95b7a/models/face_detection_yunet) · [Google Face Mesh V2 model card](https://storage.googleapis.com/mediapipe-assets/Model%20Card%20MediaPipe%20Face%20Mesh%20V2.pdf) · [Pinned ONNX conversion](https://huggingface.co/naklitechie/face-landmarks-onnx/tree/575c33816c840c5b156398adb485e4f8d138adc2) · [ONNX Runtime Java](https://onnxruntime.ai/docs/get-started/with-java.html)

YuNet processes a 320 × 320 image and maps its rectangles back to frame pixels. Its experimental detection threshold is 0.72. One usable face of at least 38 pixels on its shorter side supplies an expanded crop. Face Mesh processes a 256 × 256 RGB float tensor in [0, 1]. It supplies 478 XYZ landmarks in crop pixels and a presence logit. The worker rejects presence below 0.70, ambiguous multiple faces, severely clipped crops, nonfinite or off-frame points, and insufficient eye span. The quality display uses the smaller of YuNet confidence and Face Mesh presence. The two model scores are internal estimates of detection quality.

The 68-slot adapter fills the feature indices used by the existing EAR, MAR and pose code. The mesh indices for the two six-point eye contours are `33,160,158,133,153,144` and `362,385,387,263,373,380`. The inner mouth maps from `78,82,13,312,308,317,14,87`. Pose also uses chin 152, nose 1, and mouth corners 61 and 291. The original detectors keep their own geometric validity gates. The separately displayed dense and iris overlays never enter session history.

Face inference always runs on the monitoring worker. The modern provider reacquires from a fresh detection after every rejected observation, so it cannot carry forward a stale face. A center shift beyond 70% of the larger face scale or a scale change beyond 2× breaks continuity for one observation before reacquisition. Optional fixed contrast and brightness lift applies only to model inputs and can help inspect lighting sensitivity. There is no temporal smoothing of EAR or MAR geometry. Pose and gaze retain their separate timestamp-aware filters. The crop, generic calibration, and the square detector input can introduce biases with profile views, occlusion and extreme aspect ratios. Individual reliability improvements require labelled evaluation. [Provider comparison and measured timings](../vision-provider-comparison.md)

Install locally with `./scripts/download-models.sh`. The setup script verifies SHA-256 before replacing files. Models remain separate from the application bundle and are never committed. Java handles both inference paths after installation. [Model setup](../../models/README.md) · [Apple Silicon packaging](../packaging.md)
