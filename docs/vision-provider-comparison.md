# Vision provider comparison

Both providers were run against the same generated 400 × 504, 25 fps, 75-frame MP4 on an Apple Silicon Mac using the Java 25 runtime in the packaged macOS app and the pinned local models. The clip repeats a public NASA portrait for 50 frames and displays a blank image for the remaining 25. The worker ran unpaced. Face time includes face detection and landmark processing, including frames without a face. Phone time includes preprocessing, inference and decoding only on sampled frames. The reported percentiles include initial inference. [NASA portrait source](https://www.nasa.gov/former-astronaut-eileen-collins/)

| Provider | Frames with landmarks | Iris gaze coverage | Face p50 / p95 | Phone p50 / p95 |
| --- | ---: | ---: | ---: | ---: |
| Haar / LBF | 50 of 75 | 0.0% | 25.51 / 27.81 ms | 13.93 / 58.85 ms (9 samples) |
| YuNet / Face Mesh V2 | 50 of 75 | 66.2% | 11.48 / 13.55 ms | 13.80 / 14.70 ms (9 samples) |

The modern provider returned 478 landmarks and model quality 0.932 on the original portrait in a separate native test. A single still portrait and a blank transition do not measure general face-tracking accuracy. These timing measurements apply to the stated fixture and machine. Camera conditions, resolution, composition and model warm-up change both latency and quality.

To reproduce with a generated fixture or a consented local recording:

```bash
./scripts/download-models.sh
./scripts/evaluate.sh vision-benchmark /absolute/path/to/local.mp4 models
```

The command verifies that the requested provider actually initialized and reports fallback as a benchmark failure. The sample size follows the clip, up to 100,000 timed frames per provider.
