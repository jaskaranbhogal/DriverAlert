# References and acknowledgments

- Eye openness, temporal thresholds and blink counting derive from a landmark-distance approach. [Soukupová and Čech, Real-Time Eye Blink Detection Using Facial Landmarks](https://vision.fe.uni-lj.si/cvww2016/proceedings/papers/05.pdf)
- The vision pipeline uses OpenCV frontal Haar detection and an upstream LBF fit. [Model files, pinned revisions and checksums](../models/README.md) · [OpenCV Facemark tutorial](https://docs.opencv.org/4.x/d7/dec/tutorial_facemark_usage.html)
- Head pose uses OpenCV Perspective-n-Point and reprojection checks. [OpenCV 4.11 solvePnP](https://docs.opencv.org/4.11.0/d5/d1f/calib3d_solvePnP.html)
- JavaCV supplies the bindings and packaged native artifacts. [JavaCV 1.5.12](https://github.com/bytedeco/javacv/tree/1.5.12)
- DriverAlert uses JDK 25 packaging tools for the macOS application image. [Oracle JDK 25 jpackage](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html)
- License and usage information for pretrained models and bundled components is listed in the project notices. [Third-party notices](../THIRD_PARTY_NOTICES.md)
