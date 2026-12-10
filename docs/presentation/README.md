# CSC311 extra-credit submission

**Title:** DriverAlert: Real-Time Driver Drowsiness and Distraction Detection with Java and OpenCV

**Authors:** Jaskaran Bhogal and Dev Mondal

**Abstract:** DriverAlert is a Java desktop research prototype that uses computer vision to observe eye closure, blinking, mouth movement, head orientation, gaze and visible phone objects in webcam and recorded video. The application integrates OpenCV, ONNX Runtime and JavaFX with background processing, personalized calibration, explainable experimental fatigue assessment, local session analytics and report exports. A controlled synthetic benchmark compared modern YuNet/Face Mesh tracking with legacy Haar/LBF tracking, measuring 136.97 versus 47.24 processing FPS on an Apple M2. The documented validation suite passed 247 tests. The prototype illustrates advanced Java programming and local machine-learning inference; synthetic results do not establish real-world driving safety or physiological fatigue accuracy.

## Submission checklist

Professor Moaath Alrajab requested the following by midnight on December 9:

- [x] [Presentation title and abstract (Google Docs)](https://docs.google.com/document/d/1fKbajnysOB8dnkjUWihULwpsV5N9VxVjzf8QJMaIo9c/edit?usp=sharing).
- [x] [Presentation slides (Google Slides)](https://docs.google.com/presentation/d/1_q4R__n4Wdf5HXMgQbJyuDa0mCD38H3DzsXE1xlIqPc/edit?usp=sharing).
- [x] [Video presentation and application demonstration (YouTube)](https://youtu.be/pmUFbyzfmEA).
- [x] [GitHub repository](https://github.com/jaskaranbhogal/DriverAlert).
- [x] Supporting materials: [stage documentation](../README.md), [architecture](../architecture.md), [benchmark results](../stages/stage-17.md) and the [Figma prototype](https://www.figma.com/proto/Low1yeta89qQijn5Wz2W8A/Jaskaran-Bhogal-s-team-library?node-id=3312-43&p=f&t=8ybvNc5RcdW7YLOo-1&scaling=min-zoom&content-scaling=fixed&page-id=0%3A1&starting-point-node-id=3312%3A43&show-proto-sidebar=1).
- [x] Submit the completed materials to the professor.

No in-class presentation is required.

## Suggested presentation sequence

1. Problem, motivation and research scope.
2. Java technology stack and UML architecture.
3. Camera capture, facial tracking, EAR/MAR and pose/gaze calculations.
4. Guided calibration and monitoring demonstration while seated and stationary.
5. Session analytics, history and export demonstration.
6. Modern versus legacy benchmark, automated testing and limitations.
7. Contributions and conclusion.
