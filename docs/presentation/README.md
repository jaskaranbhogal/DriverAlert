# CSC311 extra-credit submission

**Title:** DriverAlert: Real-Time Driver Drowsiness and Distraction Detection with Java and OpenCV

**Authors:** Jaskaran Bhogal and Dev Mondal

**Abstract:** DriverAlert is a Java desktop research prototype that uses computer vision to observe eye closure, blinking, mouth movement, head orientation, gaze and visible phone objects in webcam and recorded video. The application integrates OpenCV, ONNX Runtime and JavaFX with background processing, personalized calibration, explainable experimental fatigue assessment, local session analytics and report exports. A controlled synthetic benchmark compared modern YuNet/Face Mesh tracking with legacy Haar/LBF tracking, measuring 136.97 versus 47.24 processing FPS on an Apple M2. The documented validation suite passed 247 tests. The prototype illustrates advanced Java programming and local machine-learning inference; synthetic results do not establish real-world driving safety or physiological fatigue accuracy.

## Submission checklist

Professor Moaath Alrajab requested the following by midnight on December 9:

- [x] Presentation title and abstract (above).
- [ ] Presentation slides (add final PDF or PPTX here).
- [ ] Video presentation and application demonstration (add final accessible recording link here).
- [x] [GitHub repository](https://github.com/jaskaranbhogal/DriverAlert).
- [x] Supporting materials: [stage documentation](../README.md), [architecture](../architecture.md), [benchmark results](../stages/stage-17.md) and the Figma prototype linked in the [project README](../../README.md).
- [ ] Email the completed materials to the professor; verify all links are accessible.

No in-class presentation is required.

## Suggested presentation sequence

1. Problem, motivation and research scope.
2. Java technology stack and UML architecture.
3. Camera capture, facial tracking, EAR/MAR and pose/gaze calculations.
4. Guided calibration and monitoring demonstration while seated and stationary.
5. Session analytics, history and export demonstration.
6. Modern versus legacy benchmark, automated testing and limitations.
7. Contributions and conclusion.
