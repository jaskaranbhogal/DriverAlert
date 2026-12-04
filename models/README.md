# Pretrained models

Run `./scripts/download-models.sh` from the project root to install the pinned models. The script checks SHA-256 before installing either file and skips files that already match. The application checks the same hashes before opening the models.

| Filename | Upstream source | SHA-256 |
| --- | --- | --- |
| `haarcascade_frontalface_alt2.xml` | [OpenCV 4.11.0 raw file](https://raw.githubusercontent.com/opencv/opencv/31b0eeea0b44b370fd0712312df4214d4ae1b158/data/haarcascades/haarcascade_frontalface_alt2.xml) | `7b0c967d9abbdfbde025eb9c786947d151b6426040d07a8f9562ed8fd90724b4` |
| `lbfmodel.yaml` | [GSOC2017 raw file](https://raw.githubusercontent.com/kurnianggoro/GSOC2017/7523caa8539ef58c5f4132bf99b13c617fbb58df/data/lbfmodel.yaml) | `70dd8b1657c42d1595d6bd13d97d932877b3bed54a95d3c4733a0f740d1fd66b` |

If Bash is unavailable, download the raw files using the links above, independently verify their SHA-256 hashes (for example, `Get-FileHash -Algorithm SHA256 <path>` in PowerShell), and save them to this directory under the filenames shown. Keep model files out of Git. See the [third-party notices](../THIRD_PARTY_NOTICES.md) for upstream licensing information.
