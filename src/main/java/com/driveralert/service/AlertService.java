package com.driveralert.service;

import com.driveralert.assessment.AlertCoordinator.Signal;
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

/** Runs direct and combined audio through one clip, with preemption and request coalescing. */
public final class AlertService implements AutoCloseable {
    public enum AudioStatus { UNCHECKED, READY, FIXED_VOLUME, UNAVAILABLE }

    interface Playback extends AutoCloseable {
        boolean open() throws LineUnavailableException;
        void setVolume(double volume);
        void start();
        default void startCombined() { start(); }
        void stop();
        @Override void close();
    }

    private record Request(Signal signal, int episode, double volume) {
        boolean sounding() { return signal != Signal.SILENT; }
    }

    private static final System.Logger LOG = System.getLogger(AlertService.class.getName());

    private final ExecutorService worker;
    private final Playback playback;
    private volatile AudioStatus audioStatus = AudioStatus.UNCHECKED;

    // Requests are coalesced without holding this lock during any device calls.
    private Request requested = new Request(Signal.SILENT, 0, 0.65);
    private boolean scheduled;
    private boolean closed;
    private int lastCombinedEpisode;
    private int lastDistractionEpisode;

    // Used solely by the audio worker.
    private Signal playing = Signal.SILENT;
    private int playedEpisode;
    private boolean released;

    public AlertService() {
        this(new TonePlayback(), Executors.newSingleThreadExecutor(task ->
                Thread.ofPlatform().daemon().name("driveralert-audio").unstarted(task)));
    }

    AlertService(Playback playback, ExecutorService worker) {
        this.playback = playback;
        this.worker = worker;
    }

    public void update(DriverStatus status, boolean muted, double volume) {
        Objects.requireNonNull(status);
        update(status == DriverStatus.DROWSINESS_WARNING ? Signal.DIRECT_EAR : Signal.SILENT, 0, muted, volume);
    }

    public synchronized void beginSession() {
        lastCombinedEpisode = 0;
        lastDistractionEpisode = 0;
    }

    public synchronized void suppressDistraction(int episode) {
        lastDistractionEpisode = Math.max(lastDistractionEpisode, episode);
    }

    public synchronized void update(Signal signal, int episode, boolean muted, double volume) {
        if (closed) {
            return;
        }
        double level = Double.isFinite(volume) ? Math.clamp(volume, 0, 1) : 0;
        Signal effective = muted || level == 0 ? Signal.SILENT : signal;
        boolean oneShot = signal == Signal.COMBINED || signal == Signal.DISTRACTION;
        if (oneShot) {
            int previous = signal == Signal.COMBINED ? lastCombinedEpisode : lastDistractionEpisode;
            boolean continuing = requested.signal() == signal && requested.episode() == episode;
            if (episode <= 0 || episode <= previous && !continuing) {
                effective = Signal.SILENT;
            }
            if (signal == Signal.COMBINED) lastCombinedEpisode = Math.max(previous, episode);
            else lastDistractionEpisode = Math.max(previous, episode);
        }
        var next = new Request(effective, effective == Signal.COMBINED || effective == Signal.DISTRACTION ? episode : 0, level);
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
            if (playing != Signal.SILENT && (playing != next.signal() || playedEpisode != next.episode())) {
                playback.stop();
                playing = Signal.SILENT;
            }
            if (!next.sounding()) {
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
                if (closed || requested.signal() != next.signal() || requested.episode() != next.episode()) {
                    return;
                }
            }
            if (playing == Signal.SILENT) {
                if (next.signal() == Signal.COMBINED || next.signal() == Signal.DISTRACTION) {
                    playback.startCombined();
                } else {
                    playback.start();
                }
                playing = next.signal();
                playedEpisode = next.episode();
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
        playing = Signal.SILENT;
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
        public void startCombined() {
            clip.setFramePosition(0);
            clip.loop(0);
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
