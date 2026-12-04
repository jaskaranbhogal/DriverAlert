package com.driveralert.service;

import com.driveralert.model.DriverStatus;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;

/** Plays one looping alarm while the effective detection state calls for it. */
public final class AlertService implements AutoCloseable {
    public enum AudioStatus { UNCHECKED, READY, FIXED_VOLUME, UNAVAILABLE }

    interface Playback extends AutoCloseable {
        boolean open() throws LineUnavailableException;
        void setVolume(double volume);
        void start();
        void stop();
        @Override void close();
    }

    private record Request(boolean sounding, double volume) {}

    private static final System.Logger LOG = System.getLogger(AlertService.class.getName());

    private final ExecutorService worker;
    private final Playback playback;
    private volatile AudioStatus audioStatus = AudioStatus.UNCHECKED;

    // Requests are coalesced without holding this lock during any device calls.
    private Request requested = new Request(false, 0.65);
    private boolean scheduled;
    private boolean closed;

    // Used solely by the audio worker.
    private boolean playing;
    private boolean released;

    public AlertService() {
        this(new TonePlayback(), Executors.newSingleThreadExecutor(task ->
                Thread.ofPlatform().daemon().name("driveralert-audio").unstarted(task)));
    }

    AlertService(Playback playback, ExecutorService worker) {
        this.playback = playback;
        this.worker = worker;
    }

    public synchronized void update(DriverStatus status, boolean muted, double volume) {
        if (closed) {
            return;
        }
        Objects.requireNonNull(status);
        double level = Double.isFinite(volume) ? Math.clamp(volume, 0, 1) : 0;
        var next = new Request(status == DriverStatus.DROWSINESS_WARNING && !muted && level > 0, level);
        if (!next.equals(requested)) {
            requested = next;
            schedule();
        }
    }

    public AudioStatus audioStatus() {
        return audioStatus;
    }

    private void schedule() {
        if (!scheduled) {
            scheduled = true;
            worker.execute(this::applyRequests);
        }
    }

    private void applyRequests() {
        while (true) {
            Request next;
            synchronized (this) {
                next = closed ? null : requested;
            }
            if (next == null) {
                release();
                return;
            }
            apply(next);
            synchronized (this) {
                if (!closed && next.equals(requested)) {
                    scheduled = false;
                    return;
                }
            }
        }
    }

    private void apply(Request next) {
        try {
            if (!next.sounding()) {
                if (playing) {
                    playback.stop();
                    playing = false;
                }
                return;
            }
            if (audioStatus == AudioStatus.UNAVAILABLE) {
                return;
            }
            if (audioStatus == AudioStatus.UNCHECKED) {
                audioStatus = playback.open() ? AudioStatus.READY : AudioStatus.FIXED_VOLUME;
            }
            if (audioStatus == AudioStatus.READY) {
                playback.setVolume(next.volume());
            }
            synchronized (this) {
                if (closed || !requested.sounding()) {
                    return;
                }
            }
            if (!playing) {
                playback.start();
                playing = true;
            }
        } catch (LineUnavailableException | RuntimeException e) {
            audioStatus = AudioStatus.UNAVAILABLE;
            release();
            LOG.log(System.Logger.Level.DEBUG, "Warning audio is unavailable.", e);
        }
    }

    private void release() {
        if (released) {
            return;
        }
        released = true;
        playing = false;
        try {
            playback.close();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG, "Could not close warning audio.", e);
        }
    }

    @Override
    public synchronized void close() {
        if (!closed) {
            closed = true;
            schedule();
            worker.shutdown();
            // Allow ordinary audio cleanup to finish when the last window closes.
            Thread.ofPlatform().daemon(false).name("driveralert-audio-shutdown").start(() -> {
                try {
                    worker.awaitTermination(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }

    private static final class TonePlayback implements Playback {
        private static final int SAMPLE_RATE = 22_050;
        private Clip clip;
        private FloatControl volume;

        @Override
        public boolean open() throws LineUnavailableException {
            clip = AudioSystem.getClip();
            byte[] tone = generateTone();
            clip.open(new AudioFormat(SAMPLE_RATE, 16, 1, true, false), tone, 0, tone.length);
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                volume = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
            } else if (clip.isControlSupported(FloatControl.Type.VOLUME)) {
                volume = (FloatControl) clip.getControl(FloatControl.Type.VOLUME);
            }
            return volume != null;
        }

        @Override
        public void setVolume(double level) {
            double value = volume.getType() == FloatControl.Type.MASTER_GAIN ? 20 * Math.log10(level) : level;
            volume.setValue((float) Math.clamp(value, volume.getMinimum(), volume.getMaximum()));
        }

        @Override
        public void start() {
            clip.setFramePosition(0);
            clip.loop(Clip.LOOP_CONTINUOUSLY);
        }

        @Override
        public void stop() {
            clip.stop();
            clip.flush();
        }

        @Override
        public void close() {
            Clip current = clip;
            clip = null;
            volume = null;
            if (current != null) {
                current.close();
            }
        }

        private static byte[] generateTone() {
            // Two short notes with softened edges and a pause before the next pair.
            byte[] pcm = new byte[2 * SAMPLE_RATE];
            for (int frame = 0; frame < SAMPLE_RATE; frame++) {
                double time = frame / (double) SAMPLE_RATE;
                double noteTime = time < 0.18 ? time : time - 0.24;
                if (noteTime >= 0 && noteTime < 0.18) {
                    double frequency = time < 0.18 ? 740 : 990;
                    double envelope = Math.min(1, Math.min(noteTime, 0.18 - noteTime) / 0.012);
                    int sample = (int) (8500 * envelope * Math.sin(2 * Math.PI * frequency * noteTime));
                    pcm[2 * frame] = (byte) sample;
                    pcm[2 * frame + 1] = (byte) (sample >> 8);
                }
            }
            return pcm;
        }
    }
}
