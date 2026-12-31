package fi.rembo.openmewtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.tv.TvContentRating;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.media.tv.TvView;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.widget.TextView;

import java.util.List;

final class PlaybackSession {
    interface InputListener {
        // The device's own input is silent, or keeps tuning after every retry.
        void onInputStuck();
        void onInputAnswered();
        void onVideo();
    }

    private InputListener input;
    private boolean answered;
    // True while every attempt on this channel has reported tuning at most.
    private boolean onlyTuning;
    private static final String TAG = "OpenMewTV";
    private final PowerManager power;
    private boolean resumed;
    private final TrackMenu tracks;
    private TvView.TvInputCallback callback;
    private int focusGeneration;
    private boolean hasFocus;
    private int focusRetries;
    private final Runnable releaseFocus = this::releaseAudio;
    private final Runnable retryFocus = this::retryAudio;
    private static final int TIMEOUT_MS = 15000;
    private static final int SILENT_MS = 10000;
    private static final int MAX_RETRIES = 2;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TvView view;
    private final TextView notice;
    private final TuningView loader;
    private boolean fullscreen;
    private boolean tuning;
    private final SharedPreferences history;
    private final AudioManager audio;
    private AudioFocusRequest focus;
    private Channel current;
    private int retries;
    private boolean healthy;
    private boolean blocked;
    private boolean pending;
    private boolean connectionLost;
    // Last unavailable reason of this tune, or -1 when the input has not answered.
    private int reason = -1;
    private long tuneStarted;
    private final Runnable retry = this::retry;
    private final Runnable silent = this::reportStuck;

    PlaybackSession(TvView view, TextView notice, TuningView loader, TrackMenu tracks) {
        this.tracks = tracks;
        this.view = view;
        this.notice = notice;
        this.loader = loader;
        Context context = view.getContext();
        history = context.getSharedPreferences("playback", Context.MODE_PRIVATE);
        power = context.getSystemService(PowerManager.class);
        audio = context.getSystemService(AudioManager.class);
    }

    void setInputListener(InputListener listener) {
        input = listener;
    }

    // A weak signal or a lost connection never counts as stuck.
    boolean inputStuck() {
        boolean tuningForever = onlyTuning && retries >= MAX_RETRIES && !pending
                && reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING;
        return active() && current != null && !healthy && !blocked && !connectionLost
                && (!answered || tuningForever) && builtIn(current.input);
    }

    private boolean builtIn(String id) {
        TvInputManager inputs = view.getContext().getSystemService(TvInputManager.class);
        TvInputInfo info = inputs == null ? null : inputs.getTvInputInfo(id);
        return info != null && (info.getServiceInfo().applicationInfo.flags
                & ApplicationInfo.FLAG_SYSTEM) != 0;
    }

    private void reportStuck() {
        if (input != null && inputStuck()) input.onInputStuck();
    }

    private void answered() {
        if (answered) return;
        answered = true;
        if (input != null) input.onInputAnswered();
    }

    private void notOnlyTuning() {
        if (!onlyTuning) return;
        onlyTuning = false;
        if (input != null) input.onInputAnswered();
    }

    Channel lastSuccessful(List<Channel> channels) {
        long id = history.getLong("id", -1);
        String input = history.getString("input", null);
        String name = history.getString("name", null);
        for (Channel channel : channels) {
            if (channel.id == id && channel.input.equals(input) && channel.name.equals(name)) {
                return channel;
            }
        }
        return null;
    }

    private boolean active() {
        return resumed && (power == null || power.isInteractive());
    }

    void setFullscreen(boolean fullscreen) {
        this.fullscreen = fullscreen;
        updateLoader();
    }

    private void updateLoader() {
        loader.showChannel(tuning && fullscreen && active() ? current : null);
    }

    private void setTuning(boolean tuning) {
        this.tuning = tuning;
        notice.setText(null);
        updateLoader();
    }

    void pause() {
        pause(power != null && power.isInteractive());
    }

    private void pause(boolean deferRelease) {
        resumed = false;
        updateLoader();
        // Keep the in-flight tune across a brief pause (including singleTask HOME).
        handler.removeCallbacks(retry);
        handler.removeCallbacks(silent);
        handler.removeCallbacks(retryFocus);
        focusRetries = 0;
        handler.removeCallbacks(releaseFocus);
        if (deferRelease && hasFocus) handler.postDelayed(releaseFocus, 150);
        else releaseAudio();
    }

    void resume(Channel selected) {
        resumed = true;
        handler.removeCallbacks(releaseFocus);
        // The activity retains the selection even when loading finished during sleep.
        if (selected == null || !active()) {
            releaseAudio();
            return;
        }
        if (pending) {
            cancelRetry();
            scheduleRetry();
        }
        play(selected);
        updateLoader();
    }

    void play(Channel channel) {
        if (!active()) return;
        requestAudio();
        if (current != null && channel.id == current.id && channel.input.equals(current.input)
                && (healthy || pending || blocked)) return;
        cancelRetry();
        current = channel;
        retries = 0;
        onlyTuning = true;
        tune();
    }

    // Some inputs leave a frozen frame without signalling video unavailable.
    // Only an explicit viewer request may reset an apparently healthy session.
    void restartCurrent() {
        if (!active() || current == null || blocked) return;
        cancelRetry();
        retries = 0;
        onlyTuning = true;
        requestAudio();
        tune();
    }

    private void releaseAudio() {
        focusGeneration++;
        hasFocus = false;
        if (focus == null) return;
        view.setStreamVolume(0f);
        audio.abandonAudioFocusRequest(focus);
        focus = null;
        Log.i(TAG, "audio focus released");
    }

    private void retryAudio() {
        if (active() && current != null) requestAudio();
    }

    private void requestAudio() {
        handler.removeCallbacks(retryFocus);
        if (audio == null || hasFocus) return;
        releaseAudio();
        int generation = focusGeneration;
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(change -> {
                    if (generation != focusGeneration || focus == null || current == null) return;
                    Log.i(TAG, "audio focus change=" + change);
                    hasFocus = change == AudioManager.AUDIOFOCUS_GAIN && active();
                    view.setStreamVolume(hasFocus ? 1f : 0f);
                    if (change == AudioManager.AUDIOFOCUS_LOSS) releaseAudio();
                }, handler).build();
        int result = audio.requestAudioFocus(focus);
        Log.i(TAG, "audio focus result=" + result);
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (result == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
            focus = null;
            if (focusRetries < MAX_RETRIES) {
                focusRetries++;
                Log.i(TAG, "audio focus retry scheduled");
                handler.postDelayed(retryFocus, 1500);
            }
        } else {
            focusRetries = 0;
        }
        view.setStreamVolume(hasFocus ? 1f : 0f);
    }

    private boolean shiftAvailable, shifted;

    boolean canShift() { return active() && shiftAvailable && !blocked; }
    boolean shifted() { return shifted; }

    boolean shift(boolean pause) {
        if (!canShift()) return false;
        if (shifted != pause) {
            if (pause) view.timeShiftPause();
            else view.timeShiftResume();
            shifted = pause;
        }
        return true;
    }

    private int strength = R.string.strength_unknown;

    int strength() { return strength; }

    private void tune() {
        shiftAvailable = shifted = false;
        strength = R.string.strength_unknown;
        connectionLost = false;
        answered = false;
        reason = -1;
        tuneStarted = SystemClock.elapsedRealtime();
        Log.i(TAG, "tune");
        healthy = blocked = false;
        view.setKeepScreenOn(false);
        setTuning(true);
        // Reset before switching even on the same input. Video events only identify the input.
        callback = null;
        view.setCallback(null);
        view.reset();
        callback = new TvView.TvInputCallback() {
            private boolean first = true;

            @Override public void onTimeShiftStatusChanged(String id, int status) {
                if (this != callback) return;
                answered();
                shiftAvailable = status == TvInputManager.TIME_SHIFT_STATUS_AVAILABLE;
                if (!shiftAvailable) shifted = false;
            }

            @Override public void onSignalStrengthUpdated(String id, int value) {
                if (this != callback) return;
                answered();
                switch (value) {
                    case TvInputManager.SIGNAL_STRENGTH_STRONG: strength = R.string.strength_strong; break;
                    case TvInputManager.SIGNAL_STRENGTH_WEAK: strength = R.string.strength_weak; break;
                    case TvInputManager.SIGNAL_STRENGTH_LOST: strength = R.string.strength_lost; break;
                    default: strength = R.string.strength_unknown;
                }
            }

            @Override public void onTracksChanged(String id, List<android.media.tv.TvTrackInfo> available) {
                if (this != callback) return;
                answered();
                if (available != null) tracks.restore(view, available);
            }

            @Override public void onVideoAvailable(String id) {
                if (this != callback || blocked) return;
                if (first) Log.i(TAG, "first video");
                first = false;
                answered();
                notOnlyTuning();
                if (input != null) input.onVideo();
                cancelRetry();
                healthy = true;
                retries = 0;
                connectionLost = false;
                view.setKeepScreenOn(true);
                setTuning(false);
                history.edit().putString("input", current.input).putLong("id", current.id)
                        .putString("name", current.name).apply();
            }

            @Override public void onVideoUnavailable(String id, int reason) {
                if (this != callback) return;
                answered();
                if (reason != TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING) notOnlyTuning();
                PlaybackSession.this.reason = reason;
                Log.i(TAG, "video unavailable reason=" + reason);
                unavailable(reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING);
            }

            @Override public void onContentBlocked(String id, TvContentRating rating) {
                if (this != callback) return;
                answered();
                notOnlyTuning();
                view.setKeepScreenOn(false);
                blocked = true;
                healthy = false;
                cancelRetry();
                setTuning(false);
                notice.setText(R.string.blocked);
            }

            @Override public void onContentAllowed(String id) {
                if (this == callback && blocked) {
                    blocked = false;
                    unavailable(true);
                }
            }

            @Override public void onConnectionFailed(String id) { disconnected(); }
            @Override public void onDisconnected(String id) { disconnected(); }

            private void disconnected() {
                if (this != callback) return;
                Log.i(TAG, "input unavailable");
                lostConnection();
            }
        };
        view.setCallback(callback);
        if (audio != null) view.setStreamVolume(hasFocus ? 1f : 0f);
        scheduleRetry();
        try {
            view.tune(current.input, TvContract.buildChannelUri(current.id));
        } catch (RuntimeException unavailable) {
            Log.i(TAG, "tune unavailable");
            lostConnection();
        }
    }

    private void lostConnection() {
        // A dead session cannot deliver the first frame. Keep the longer
        // timeout for a connected tuner that is still acquiring a signal.
        if (connectionLost || blocked) return;
        connectionLost = true;
        answered();
        notOnlyTuning();
        shiftAvailable = shifted = false;
        strength = R.string.strength_unknown;
        cancelRetry();
        unavailable(true);
    }

    private void unavailable(boolean tuning) {
        if (blocked) return;
        healthy = false;
        view.setKeepScreenOn(false);
        setTuning(tuning);
        if (!tuning) notice.setText(R.string.no_video);
        scheduleRetry();
    }

    private void retry() {
        pending = false;
        handler.removeCallbacks(silent);
        if (current == null || healthy || blocked) return;
        reportStuck();
        if (!active() || retries >= MAX_RETRIES) {
            Log.w(TAG, "retry stopped retries=" + retries + " reason=" + reason
                    + " lost=" + connectionLost + " ms=" + (SystemClock.elapsedRealtime() - tuneStarted));
            setTuning(false);
            // Retuning recreates the input service but keeps its process, so a tuner stuck
            // in the process or below it can survive every attempt.
            boolean stuck = connectionLost || reason == -1
                    || reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING;
            notice.setText(stuck ? R.string.not_opened : R.string.no_video);
            return;
        }
        retries++;
        Log.i(TAG, "retry " + retries);
        tune();
    }

    private void scheduleRetry() {
        if (pending || !active()) return;
        Log.i(TAG, "retry scheduled");
        pending = true;
        if (!answered) handler.postDelayed(silent, SILENT_MS);
        handler.postDelayed(retry, connectionLost ? (retries == 0 ? 1500 : 4000) : TIMEOUT_MS);
    }

    private void cancelRetry() {
        handler.removeCallbacks(retry);
        handler.removeCallbacks(silent);
        pending = false;
    }

    void stop() {
        pause(false);
        cancelRetry();
        shiftAvailable = shifted = false;
        current = null;
        view.setKeepScreenOn(false);
        callback = null;
        view.setCallback(null);
        view.reset();
        setTuning(false);
    }
}
