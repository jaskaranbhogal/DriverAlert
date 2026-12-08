package com.driveralert.vision;

import com.driveralert.detection.MouthAspectRatio;
import com.driveralert.detection.TimedSmoother;
import java.util.List;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.Point;
import org.bytedeco.opencv.opencv_core.RectVector;
import org.bytedeco.opencv.opencv_core.Scalar;

import static com.driveralert.vision.LandmarkDetector.EYE_POINT_COUNT;
import static com.driveralert.vision.LandmarkDetector.FIRST_EYE_START;
import static com.driveralert.vision.LandmarkDetector.SECOND_EYE_START;
import static org.bytedeco.opencv.global.opencv_imgproc.FILLED;
import static org.bytedeco.opencv.global.opencv_imgproc.LINE_AA;
import static org.bytedeco.opencv.global.opencv_imgproc.circle;
import static org.bytedeco.opencv.global.opencv_imgproc.rectangle;
import static org.bytedeco.opencv.global.opencv_imgproc.line;

public final class FrameAnnotator implements AutoCloseable {
    private final Scalar faceColor = new Scalar(167, 224, 89, 0);
    private final Scalar landmarkColor = new Scalar(241, 236, 229, 0);
    private final Scalar eyeColor = new Scalar(65, 197, 255, 0);
    private final Scalar mouthColor = new Scalar(245, 173, 102, 0);
    private final Scalar lowerLipColor = new Scalar(255, 214, 144, 0);
    private final Scalar cropColor = new Scalar(80, 190, 240, 0);
    private final Point endpoint = new Point();
    private final TimedSmoother[] lipFilters = new TimedSmoother[44];
    private final Point center = new Point();
    private final Scalar phoneColor = new Scalar(180, 199, 239, 0);

    public FrameAnnotator() {
        for (int i = 0; i < lipFilters.length; i++) lipFilters[i] = new TimedSmoother(150, 50, 6);
    }

    public void resetLips() {
        for (var filter : lipFilters) filter.reset();
    }

    public void drawLips(Mat frame, List<LandmarkDetector.Landmark> dense, long time) {
        drawLip(frame, dense, true, time);
        drawLip(frame, dense, false, time);
    }

    private void drawLip(Mat frame, List<LandmarkDetector.Landmark> dense, boolean upper, long time) {
        int offset = upper ? 0 : 22;
        boolean previous = false;
        for (int index : MeshMouth.contour(upper)) {
            var point = dense.get(index);
            double x = lipFilters[offset++].observe(point == null ? Double.NaN : point.x(), time);
            double y = lipFilters[offset++].observe(point == null ? Double.NaN : point.y(), time);
            if (point != null) {
                endpoint.x((int) Math.round(x)).y((int) Math.round(y));
                if (previous) line(frame, center, endpoint, upper ? mouthColor : lowerLipColor, 2, LINE_AA, 0);
                center.x(endpoint.x()).y(endpoint.y());
            }
            previous = point != null;
        }
    }

    public void drawCrop(Mat frame, FaceRegion region) {
        if (region == null) return;
        double h = region.side() / 2;
        cropEdge(frame, region, -h, -h, h, -h);
        cropEdge(frame, region, h, -h, h, h);
        cropEdge(frame, region, h, h, -h, h);
        cropEdge(frame, region, -h, h, -h, -h);
    }

    private void cropEdge(Mat frame, FaceRegion region, double u, double v, double nextU, double nextV) {
        center.x((int) Math.round(region.sourceX(u, v))).y((int) Math.round(region.sourceY(u, v)));
        endpoint.x((int) Math.round(region.sourceX(nextU, nextV))).y((int) Math.round(region.sourceY(nextU, nextV)));
        line(frame, center, endpoint, cropColor, 1, LINE_AA, 0);
    }

    public void draw(Mat preview, RectVector faces, List<LandmarkDetector.Landmark> landmarks,
                     boolean showLandmarks, boolean showMouth, boolean leftEye, boolean rightEye) {
        for (long i = 0; i < faces.size(); i++) {
            try (var face = faces.get(i)) {
                rectangle(preview, face, faceColor, 2, LINE_AA, 0);
            }
        }
        for (int i = 0; i < landmarks.size(); i++) {
            var landmark = landmarks.get(i);
            boolean mouth = i >= MouthAspectRatio.FIRST_INDEX;
            if (landmark == null || (mouth ? !showMouth : !showLandmarks)) {
                continue;
            }
            boolean left = i >= SECOND_EYE_START && i < SECOND_EYE_START + EYE_POINT_COUNT;
            boolean right = i >= FIRST_EYE_START && i < FIRST_EYE_START + EYE_POINT_COUNT;
            if (left && !leftEye || right && !rightEye) continue;
            center.x(Math.round(landmark.x())).y(Math.round(landmark.y()));
            boolean eye = left || right;
            circle(preview, center, eye || mouth ? 3 : 2, mouth ? mouthColor : eye ? eyeColor : landmarkColor, FILLED, LINE_AA, 0);
        }
    }

    public void drawExtras(Mat frame, List<LandmarkDetector.Landmark> dense, boolean mesh, boolean iris,
                           List<PhoneDetection> phones) {
        if (mesh || iris) {
            for (int i = 0; i < dense.size(); i++) {
                if (i < 468 ? !mesh : !iris) continue;
                var point = dense.get(i);
                if (point == null) continue;
                center.x(Math.round(point.x())).y(Math.round(point.y()));
                circle(frame, center, i < 468 ? 1 : 2, i < 468 ? landmarkColor : eyeColor, FILLED, LINE_AA, 0);
            }
        }
        for (var phone : phones) {
            try (var box = new org.bytedeco.opencv.opencv_core.Rect((int) phone.left(), (int) phone.top(),
                    (int) Math.ceil(phone.right() - phone.left()), (int) Math.ceil(phone.bottom() - phone.top()))) {
                rectangle(frame, box, phoneColor, 2, LINE_AA, 0);
            }
        }
    }

    @Override
    public void close() {
        endpoint.close();
        cropColor.close();
        lowerLipColor.close();
        phoneColor.close();
        center.close();
        eyeColor.close();
        mouthColor.close();
        landmarkColor.close();
        faceColor.close();
    }
}
