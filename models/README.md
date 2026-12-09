# Pretrained models

Run `./scripts/download-models.sh` from the project root to install the pinned models. The script checks SHA-256 before installing each file and skips files that already match. The application checks the same hashes before opening the models.

| Filename | Upstream source | SHA-256 |
| --- | --- | --- |
| `haarcascade_frontalface_alt2.xml` | [OpenCV 4.11.0 raw file](https://raw.githubusercontent.com/opencv/opencv/31b0eeea0b44b370fd0712312df4214d4ae1b158/data/haarcascades/haarcascade_frontalface_alt2.xml) | `7b0c967d9abbdfbde025eb9c786947d151b6426040d07a8f9562ed8fd90724b4` |
| `lbfmodel.yaml` | [GSOC2017 raw file](https://raw.githubusercontent.com/kurnianggoro/GSOC2017/7523caa8539ef58c5f4132bf99b13c617fbb58df/data/lbfmodel.yaml) | `70dd8b1657c42d1595d6bd13d97d932877b3bed54a95d3c4733a0f740d1fd66b` |

| `face_detection_yunet_2023mar.onnx` | [OpenCV Zoo 2023mar pinned binary](https://media.githubusercontent.com/media/opencv/opencv_zoo/f12e12798e8314f7c074a6656816c048dcc95b7a/models/face_detection_yunet/face_detection_yunet_2023mar.onnx) | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` |
| `face_landmarks.onnx` | [Face Mesh V2 ONNX revision](https://huggingface.co/naklitechie/face-landmarks-onnx/resolve/575c33816c840c5b156398adb485e4f8d138adc2/face_landmarks.onnx) | `f38c3321ceffbc9e95103480ad38cc3f52e7e1bde2bcee7cd9355d0b9138ac0c` |
| `yolox_nano.onnx` | [Megvii 0.1.1rc0 release](https://github.com/Megvii-BaseDetection/YOLOX/releases/download/0.1.1rc0/yolox_nano.onnx) | `c789161ed43c8269fcd4e67c67eeeb4e80c622da2eb296a20bc6007bd18a0b7d` |

The modern face provider needs both YuNet and Face Mesh. Haar/LBF remains available when either modern file is missing or invalid. YOLOX availability is independent. After setup all inference runs offline. Stage 13 uses these same model files. The 478-point mesh supplies native lip, pose and iris geometry. The live provider display identifies the active model family. [Topology and tracking details](../docs/stages/stage-13.md)

If Bash is unavailable, download the raw files using the links above, independently verify their SHA-256 hashes (for example, `Get-FileHash -Algorithm SHA256 <path>` in PowerShell), and save them to this directory under the filenames shown. Keep model files out of Git. See the [third-party notices](../THIRD_PARTY_NOTICES.md) for upstream licensing information.
