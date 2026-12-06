# Third-party notices

DriverAlert uses JavaFX and Bytedeco's JavaCV and OpenCV packages through Maven. The proof of concept uses the JavaCV LBF video example as an API reference. [JavaFX license](https://github.com/openjdk/jfx/blob/master/LICENSE), [JavaCV license](https://github.com/bytedeco/javacv/blob/1.5.12/LICENSE.txt), [OpenCV license](https://github.com/opencv/opencv/blob/4.11.0/LICENSE), [JavaCV example](https://github.com/bytedeco/javacv/blob/1.5.12/samples/LBFFacemarkExampleWithVideo.java).

## Pretrained model weights

- **Haar cascade** (`haarcascade_frontalface_alt2.xml`) was created by Rainer Lienhart. The file itself carries the Intel License Agreement for Open Source Computer Vision Library, copyright © 2000 Intel Corporation. It sets notice, disclaimer, and endorsement conditions for redistribution. The local download preserves the embedded notice. [Pinned OpenCV source and embedded license](https://github.com/opencv/opencv/blob/31b0eeea0b44b370fd0712312df4214d4ae1b158/data/haarcascades/haarcascade_frontalface_alt2.xml).
- **LBF Facemark** (`lbfmodel.yaml`) is downloaded from the GSOC2017 repository maintained by `kurnianggoro`. Redistribution permissions for the pretrained weights and rights associated with their training data are unconfirmed. The model remains an upstream download for local setup. [Pinned GSOC2017 source](https://github.com/kurnianggoro/GSOC2017/blob/7523caa8539ef58c5f4132bf99b13c617fbb58df/data/lbfmodel.yaml).

Neither download is bundled with DriverAlert. The [model setup page](models/README.md) records the exact upstream revisions and hashes.

Session JSON serialization uses Jackson's core, databind and JDK 8 datatype modules under the Apache License 2.0. Dependency JARs include their respective notices. [Jackson project](https://github.com/FasterXML/jackson)
