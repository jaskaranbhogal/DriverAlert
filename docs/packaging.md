# Package and install on Apple Silicon macOS

Use a native arm64 JDK 25. Build from the checkout using the Maven Wrapper and the JDK 25 `jpackage` tool. It builds an app image for the host platform using a bundled runtime. [Oracle JDK 25 jpackage](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html)

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
./scripts/package-macos.sh
```

The default output is `target/package/DriverAlert.app`. Supply another destination as the first argument to preserve an existing bundle. The build uses the pinned JavaFX 25 macOS arm64 artifacts plus the JavaCV, JavaCPP, OpenBLAS, OpenCV, and FFmpeg Java bindings and arm64 libraries. The pinned ONNX Runtime Java archive includes the Apple Silicon CPU libraries used for modern gaze and phone inference. The bundle includes an original native ICNS icon, a camera permission purpose string, the Java runtime, the verified-model setup script and third-party notices. The application identifies itself as `1.0.0-SNAPSHOT`. The macOS bundle uses the numeric version `1.0.0`.

For a local install, place the application where you normally keep local desktop apps. Install the verified model files independently. Model weights are kept outside the app image. From the project root, the bundled helper can install the known model versions into the default per-user folder.

```bash
./target/package/DriverAlert.app/Contents/app/download-models.sh \
  "$HOME/Library/Application Support/DriverAlert/models"
```

Open `DriverAlert.app` from Finder. If prompted, grant DriverAlert camera access in macOS System Settings → Privacy & Security → Camera. Resume monitoring with Start. Launching from Terminal is also possible through `DriverAlert.app/Contents/MacOS/DriverAlert`. Pass `--video=/absolute/path/clip.mp4` to preselect a local recording for playback.

`DRIVERALERT_MODELS_DIR` and `DRIVERALERT_DATA_DIR`, or the corresponding `driveralert.modelsDir` and `driveralert.dataDir` JVM properties, can override the default directories. Maven launches normally read from the checkout's `models/`. The app image always defaults to the per-user directory and can start from an unrelated working directory.

## Verification and distribution

The local app-image build succeeded on Apple Silicon with Java 25.0.2. Its own Java runtime and packaged classpath processed all 100 frames of the synthetic 640 × 480 fixture from a working directory outside the repository root. The package footprint was about 151 MiB. The native launcher was exercised separately. The managed runner lacked a usable macOS display, so graphical startup, Finder launch and TCC camera-permission acceptance remain pending on a desktop.

Developer ID signing, notarization and public distribution are outside this handoff. Follow macOS prompts and organization policies if a local image cannot be opened. No Windows, Intel Mac or Linux desktop bundles were built. The Maven fallback remains `./scripts/download-models.sh` then `./mvnw javafx:run`.
