package fi.rembo.openmewtv;

import android.content.Context;
import android.media.tv.TvContract;
import android.media.tv.TvRecordingClient;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

// One foreground recording. The input owns the recorded programme and its storage.
final class LiveRecording extends TvRecordingClient.RecordingCallback {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finish(R.string.record_error);
    private TvRecordingClient client;
    private boolean started, stopping;

    LiveRecording(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean active() { return client != null; }

    void begin(Channel channel) {
        try {
            client = new TvRecordingClient(context, "OpenMewTV", this, main);
            main.postDelayed(timeout, 15000);
            client.tune(channel.input, TvContract.buildChannelUri(channel.id));
        } catch (RuntimeException unavailable) {
            finish(R.string.record_error);
        }
    }

    @Override public void onTuned(Uri uri) {
        if (!active() || started || stopping) return;
        main.removeCallbacks(timeout);
        try {
            client.startRecording(null);
            started = true;
            Toast.makeText(context, R.string.record_started, Toast.LENGTH_SHORT).show();
        } catch (RuntimeException unavailable) {
            finish(R.string.record_error);
        }
    }

    void stop() {
        if (!active() || stopping) return;
        stopping = true;
        if (!started) {
            finish(0);
            return;
        }
        try {
            main.postDelayed(timeout, 10000);
            client.stopRecording();
        } catch (RuntimeException unavailable) {
            finish(R.string.record_error);
        }
    }

    @Override public void onRecordingStopped(Uri uri) {
        finish(uri == null ? R.string.record_error : R.string.record_saved);
    }

    @Override public void onError(int error) { finish(R.string.record_error); }
    @Override public void onDisconnected(String input) { finish(R.string.record_error); }
    @Override public void onConnectionFailed(String input) { finish(R.string.record_error); }

    private void finish(int message) {
        main.removeCallbacks(timeout);
        TvRecordingClient old = client;
        client = null;
        if (old != null) old.release();
        if (message != 0) Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
}
