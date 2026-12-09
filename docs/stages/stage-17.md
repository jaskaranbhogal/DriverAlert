# Stage 17 · Final technical validation

DriverAlert is an educational research prototype. The checks below cover the desktop application and the observable indicators it produces on controlled inputs. Stationary webcam and real-behavior validation remain pending.

## Automated checks

Run `./mvnw clean compile`, `./mvnw clean test`, and `./mvnw -B clean verify` with JDK 25. Both test runs passed **247 tests**, with zero failures, errors, or skips. The calibration tests cover step order, retry, overlapping or invalid captures, skip and cancellation, tracking changes, saved-value retention, atomic writes, malformed files, version/provider isolation, individual and global reset, restart, and warning and event suppression. The regression suite exercises eye, mouth, pose, gaze and phone logic, fatigue, audio routing, analytics, reports, and source lifecycle.

## Native provider comparison

Both providers processed the same encoded Stage 13 portrait-motion fixture on an Apple M2 with eight CPU cores, 16 GiB RAM, macOS 26.6.2 (arm64), and Java 25.0.4.1. The 330-frame, 640 × 480, 30 FPS clip applies roll, position, scale, lighting, occlusion, absence, and duplicate-face transforms to a public-domain portrait. The test used the pinned models, unpaced playback, and phone inference switched off. The table reports a matched run with each provider in a fresh JVM.

| Measurement | YuNet / Face Mesh | Haar / LBF |
| --- | ---: | ---: |
| Worker processing FPS | 136.97 | 47.24 |
| Face inference mean / median / p95 | 6.50 / 4.34 / 12.21 ms | 20.33 / 17.95 / 33.72 ms |
| Detector invocations | 118 / 330 (35.8%) | 330 / 330 (100%) |
| Face frames | 254 / 330 (77.0%) | 217 / 330 (65.8%) |
| Bilateral EAR frames | 254 / 330 | 217 / 330 |
| Mouth frames | 254 / 330 | 217 / 330 |
| Accepted pose frames | 248 / 330 | 213 / 330 |
| Iris frames | 254 / 330 | Unavailable |
| Face frames during labeled roll | 60 / 60 | 23 / 60 |
| Reacquisition at the three labeled returns | 0 / 0 / 0 ms | 0 / 0 / 0 ms |
| Process wall time | 5.07 s | 9.38 s |
| Process CPU time, user + kernel | 9.92 + 1.91 s | 37.63 + 2.91 s |
| Peak process RSS | 313.1 MiB | 407.2 MiB |

Processing time excludes decode and playback pacing. Inference sums detector and landmark work for frames where either ran, and includes the initial frames. Process timing and RSS include JVM and native startup, model loading, decoding, preview copies and report generation. CPU time can exceed wall time because inference uses multiple threads. Both providers returned no accepted face for the 6 occlusion, 30 absence, and 40 duplicate-face frames. Reacquisition uses the first available source timestamp at each marked return. A reported 0 ms means tracking was valid on the first labeled frame at 30 FPS.

Stage 13 reported 131.9 processing FPS, 12.87 ms p95, 118 YuNet calls, and 254 valid face frames on this clip. Its earlier baseline reported 77.0 FPS, 14.69 ms p95, 330 YuNet calls, and 252 valid face frames. The older Haar/LBF run also reported 217 valid face frames, including 23 roll frames. An initial Stage 17 run measured 136.33 and 45.47 processing FPS respectively. Timing and process memory vary with machine load and startup. [Stage 13 report](stage-13.md#evaluation)

## Labeled synthetic event results

The labeled development fixture feeds timestamped observations directly to the temporal pipeline. It bypasses both native providers. The portrait-motion clip supplies tracking labels and contains no annotated eye or mouth events.

| Event | Fixed EAR TP / FP / FN | Personalized EAR TP / FP / FN |
| --- | ---: | ---: |
| Blink | 2 / 0 / 0 | 2 / 0 / 0 |
| Extended closure | 1 / 0 / 1 | 2 / 1 / 0 |
| Direct EAR warning | 1 / 0 / 1 | 2 / 1 / 0 |
| Potential yawn | 2 / 0 / 0 | 2 / 0 / 0 |

The variable-rate synthetic mouth fixture separately yielded 2 / 0 / 1 at the default 1,500 ms, 3 / 0 / 0 at 1,000 ms, and 3 / 1 / 0 at 750 ms. Labeled mouth-state accuracy was 100% on that trace. The tests leave the default duration at 1,500 ms. These small controlled inputs establish reproducible classifier behavior and provide no real-world accuracy estimate.

## Application regression checks

The JavaFX smoke exercised the compact and expanded dashboard, calibration controls during recorded playback, all four sections, charts, settings, preview delivery, history save and inspection, EOF, replay, Stop, missing input, and source switching. Exports and audio routing are covered by the automated suite.

The native phone-enabled benchmark completed all 330 portrait frames for both providers and issued 30 YOLOX inference calls each. The positive phone photo produced one detected box at confidence 0.871. A separate generated portrait-and-blank clip matched all 24 labeled gaze-unavailable samples and all 24 no-phone samples, with zero distraction warnings. [Distraction fixtures](../distraction-evaluation.md)

The procedural pipeline benchmark also completed at 320 × 240 and 640 × 480. After excluding 20 of 100 frames as warm-up, processing throughput was 122.44 and 118.43 FPS respectively, with 64 successful fits in each 80-frame sample. These values describe the generated fixture on this host.

Physical checks still include camera permission and device release, the four captures with a live participant, human yaw and pitch, natural blinks and yawns, gaze and phone behavior, speaker output, and sustained monitoring under typical lighting and occlusion. [Stationary acceptance checklist](../testing.md#stages-16-and-17-acceptance)

## Reproduce

Generate the Stage 13 portrait clip using the [pinned portrait and fixture instructions](../evaluation.md#reproduce-the-synthetic-comparisons). Make two copies of the manifest beside the same clip, changing only `requestedProvider`.

```bash
fixture=evaluation-data/local/stage-13
sed 's/"MODERN"/"LEGACY"/' "$fixture/portrait-motion.json" > "$fixture/legacy.json"
./scripts/evaluate.sh tracking-annotations "$fixture/portrait-motion.json" models "$fixture/modern-results.json"
./scripts/evaluate.sh tracking-annotations "$fixture/legacy.json" models "$fixture/legacy-results.json"
./scripts/evaluate.sh evaluate evaluation-data/manifests/synthetic-development.json target/stage-17
./scripts/evaluate.sh mouth-fixture
./scripts/evaluate.sh vision-benchmark "$fixture/portrait-motion.mp4" models
./scripts/evaluate.sh benchmark-fixture synthetic target/fixtures 20
./scripts/smoke-gui.sh "$fixture/portrait-motion.mp4" target/gui-smoke
```

To reproduce the process-level results on macOS, build the runtime classpath first and time the Java launcher directly with `/usr/bin/time -lp`, using one JVM for each provider. Timing `scripts/evaluate.sh` includes Maven. The tracking report includes per-condition feature counts and per-phase inference percentiles. [Evaluation protocol](../evaluation.md#stage-13-facial-tracking)
