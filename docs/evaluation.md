# Reproducible evaluation

DriverAlert detects observable patterns in eye, mouth and head measurements. Its experimental score is an indicator aggregate. These experiments do not validate physiological fatigue, driving fitness or automotive performance.

## Hypotheses and inputs

| Experiment | Hypothesis | Evidence |
| --- | --- | --- |
| A · EAR thresholds | A baseline-scaled threshold can recover an annotated borderline closure and can also add false positives | Fixed and personalized configurations see the same synthetic observations. For a recording, use paired runs from one file. |
| B · Direct EAR and combined notification | Additional evidence changes whether and when a combined notification is emitted | Inspect the paired timelines and contributions from a single production pass per configuration |
| C · Independent indicators | Scripted behaviors can produce separately identifiable events | Test completion or confirmation for blinks, sustained closures, potential yawns, potential nods and orientation |
| D · Environment | Lighting, glasses, distance and pose change the fraction of reliably tracked time | Run a condition suite over paired, authorized recordings |

| Condition | Current verification |
| --- | --- |
| Tracking interrupted | Synthetic observations include a 1 s interruption and recovery. Native benchmark also includes blank frames. |
| Normal and lower lighting | Pending authorized human recordings |
| Glasses and no glasses | Pending |
| Camera distance and tilt | Pending |
| Frontal and moderately rotated face | Synthesized angle transitions verified after vision. Human vision validation pending. |

Always record while seated and stationary under ordinary rested conditions. Use small stationary scripted motions and natural blinks. Use available authorized material and participant consent. Store media and annotations privately. Observe scripted closure only when stationary. Use a separate holdout participant/session or clip after settling all thresholds and tolerances.

## Annotation protocol

Use the version-1 JSON manifest as a template. For recordings set `kind` to `SCRIPTED_RECORDING`, `recording` to a relative local filename, and `partition` to `DEVELOPMENT` or `HOLDOUT`. Use a stable identifier and descriptive test condition with no subject names. Provide `baselineEar` from a separate baseline interval or stationary calibration under the same setup, or provide null for a fixed-only study. Record lighting, camera distance, angle, presence of glasses and nominal resolution in the local protocol. Keep the input identical between fixed and personalized runs.

Each reference has a unique ID, type, `timeMillis` at the expected confirmation or completion boundary, and optional `onsetMillis` at the first visible frame of the behavior. Timestamp relative to the first presented frame. Annotate independently of the detector outputs. For a direct warning, use the visible closure onset plus the configured warning duration as the expected confirmation time. Blink and nod annotations describe return to baseline. A potential yawn is annotated at mouth closure after an opening that met the configured duration. Tracking loss/recovery annotations describe the first unavailable or recovered point. Record uncertain or occluded regions separately. Use short unambiguous segments and state any exclusions in the study notes.

Freeze a symmetric inclusive tolerance per event type before running the comparison. A tolerance of 150 ms covers the 100 ms fixture sampling and expected smoothing offsets for eye and mouth events. The fixture uses 300 ms for pose events. Use physically justified tolerance for a real recording. Within each type, the runner sorts by source time and pairs each reference with the first compatible unused prediction. Predictions before the range and predictions left over are false positives. Unmatched references are false negatives. A duplicated prediction ID cannot create an additional match. Independently recorded episodes with distinct IDs remain separate predictions.

Precision = TP / (TP + FP), recall = TP / (TP + FN), and F1 = 2TP / (2TP + FP + FN). Undefined denominators produce null. Timing offset is prediction minus the annotated confirmation/completion. Onset latency is prediction minus the observed onset for matches with that annotation. Tracking coverage is valid adjacent eye time divided by analyzed span, subject to the production maximum gap. No true negatives are calculated because no independent negative observation unit has been defined.

## Run

```bash
./scripts/evaluate.sh evaluate evaluation-data/manifests/synthetic-development.json target/research
./scripts/evaluate.sh evaluate evaluation-data/local/normal.json target/research-normal
./scripts/evaluate.sh suite target/research-conditions evaluation-data/local/normal.json evaluation-data/local/dim.json
DRIVERALERT_BENCHMARK_HARDWARE="your hardware" ./scripts/evaluate.sh benchmark-fixture synthetic target/bench 20
./scripts/evaluate.sh benchmark evaluation-data/local/clip.mp4 target/bench-local 20
```

Add `paced` after the warm-up count to retain video playback waits. Use the same clip and configuration before comparing paced and unpaced results. Each resolution variant of the built-in fixture renders the same 100-frame sequence. Both implementations use the source clock. The native benchmark includes the production preview preparation and omits the JavaFX renderer. [Performance measurements](benchmark-results.md)

## Observed development results

| Configuration | Warning TP / FP / FN | Precision | Recall | F1 | Mean matched onset latency |
| --- | --- | ---: | ---: | ---: | ---: |
| Fixed (close 0.20) | 1 / 0 / 1 | 100.0% | 50.0% | 66.7% | 2,000 ms |
| Personalized (baseline 0.34, close 0.238) | 2 / 1 / 0 | 66.7% | 100.0% | 80.0% | 2,000 ms |

At 11 s the scripted 0.22 closure was missed by fixed EAR. The unannotated 0.23 segment starting at 28 s triggered one personalized warning at 30.0 s. Both configurations matched two blinks, two potential yawns, one potential nod and one sustained orientation without extras within their predeclared tolerances. Average latency from observed onset was 250 ms for blinks, 2,750 ms for yawns, 700 ms for the nod and 2,000 ms for the turn. The fixed configuration issued a direct warning at 19.0 s and no combined notifications. The personalized configuration issued direct warnings at 13.0, 19.0 and 30.0 s, with one combined notification at 29.9 s. Full-score coverage was 65.3% for both. The JSON contains episode timestamps, available indicator weights and points for emitted notifications.

These figures exercise timing, classification and reporting with deterministic development inputs. The observations bypass camera and vision, reflect chosen synthetic values, and contain very few events. Ground truth can vary with observer interpretation and source frame spacing. Haar face fitting can lose coverage under rotation or occlusion. The native procedural fixture measures computational work, including model calls, on an artificial image. Holdout and stationary hardware results remain pending.
