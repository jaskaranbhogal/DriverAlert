# Recorded-pipeline benchmark

The [Stage 17 provider comparison](stages/stage-17.md#native-provider-comparison) measures YuNet / Face Mesh and Haar / LBF on identical portrait-motion footage. It reports worker throughput, inference latency, per-feature coverage, detector frequency, reacquisition, process CPU time and peak RSS. The archived recorded-pipeline measurements below use the earlier procedural fixture.

Measured on an Apple M2 MacBook Pro with 8 CPU cores and 16 GB memory, macOS 27.0.1 (aarch64), and Java 25.0.2+10-LTS-69. DriverAlert uses the checksum-verified Haar `haarcascade_frontalface_alt2.xml` and `lbfmodel.yaml`, JavaCV 1.5.12, OpenCV 4.11.0 and the default EAR, fatigue, pose and combined scoring settings.

Both unpaced MP4 variants contain the same procedural geometric face and blank sequence encoded at 25 fps. Each had 100 frames, a 3.96 s first-to-last media span and 20 excluded warm-up frames. End-to-end delivery includes decodes. Processing throughput divides the measured frame count by total worker processing time, excluding decoder time, startup and pacing. Stage times measure only phases invoked. Preview includes annotation, color conversion and publishing an independent byte array. JavaFX display and chart rendering are outside this headless measurement.

| Resolution | Measured frames | Successful landmark fits | Eye tracking coverage | Processing FPS | Delivery FPS | Peak used Java heap |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 320 × 240 | 80 | 27 | 9.1% | 132.9 | 122.8 | 58.7 MiB |
| 640 × 480 | 80 | 61 | 70.7% | 75.6 | 74.4 | 214.9 MiB |

| Resolution | Phase | Calls | Mean (ms) | Median (ms) | P95 (ms) |
| --- | --- | ---: | ---: | ---: | ---: |
| 320 × 240 | Processing | 80 | 7.527 | 6.770 | 16.508 |
| 320 × 240 | Face | 80 | 6.498 | 5.942 | 13.301 |
| 320 × 240 | Landmarks | 27 | 1.658 | 1.524 | 2.516 |
| 320 × 240 | Pose | 27 | 0.188 | 0.140 | 0.467 |
| 320 × 240 | Assessment | 80 | 0.067 | 0.055 | 0.153 |
| 320 × 240 | Preview | 80 | 0.191 | 0.158 | 0.294 |
| 640 × 480 | Processing | 80 | 13.220 | 13.532 | 22.131 |
| 640 × 480 | Face | 80 | 11.539 | 11.584 | 19.190 |
| 640 × 480 | Landmarks | 61 | 1.427 | 1.362 | 1.657 |
| 640 × 480 | Pose | 61 | 0.106 | 0.099 | 0.151 |
| 640 × 480 | Assessment | 80 | 0.056 | 0.057 | 0.074 |
| 640 × 480 | Preview | 80 | 0.378 | 0.360 | 0.492 |

![Mean measured worker phase durations by resolution](screenshots/benchmark-phase-times.svg)

Haar detection dominated both runs. The preview path reused a separate Mat for a full BGR copy each frame. The worker now annotates its existing frame after face detection and landmark fitting, retaining the private BGRA byte copy needed for immutable snapshots. That removes a 921,600-byte BGR buffer and copy at 640 × 480. Preview mean was 0.371 ms before and 0.378 ms after in separate runs. Scene and model-fit counts matched. These runs do not establish a speedup. No Haar thresholds, subsampling or detector timing were changed.

Peak Bytedeco-tracked allocations were 3,216 bytes in this run. That counter covers allocations registered with JavaCPP and excludes most OpenCV and FFmpeg memory. Heap includes JVM allocations, the benchmark collector, preview arrays and both runs in one JVM. It cannot establish long-run growth. The input deliberately includes tracking breaks, and the two resolutions yielded different model-fit counts. Treat the data as a short worker benchmark. A longer camera/GUI profiler run is pending. Inspect JavaFX pulse time, chart rendering and OS resident memory during that run.

[Reproduce on a generated or local clip](evaluation.md#run)
