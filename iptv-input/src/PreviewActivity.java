package fi.rembo.etvinput;

import android.app.Activity;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/** Short diagnostic tune through the system TV framework. Returns to the previous app. */
public final class PreviewActivity extends Activity {
    private static final String TAG = "IptvPreview";
    private TvView view;
    private final Runnable timeout = this::finish;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri channel = Channel.find(this);
        if (channel == null) {
            finish();
            return;
        }
        view = new TvView(this);
        setContentView(view);
        view.setCallback(new TvView.TvInputCallback() {
            @Override public void onVideoAvailable(String id) {
                Log.i(TAG, "First frame rendered");
            }
            @Override public void onVideoUnavailable(String id, int reason) {
                Log.i(TAG, "Video unavailable " + reason);
            }
            @Override public void onConnectionFailed(String id) {
                Log.w(TAG, "Connection failed");
                finish();
            }
            @Override public void onDisconnected(String id) {
                Log.w(TAG, "Disconnected");
                finish();
            }
        });
        view.postDelayed(timeout, 18000);
        view.tune(Channel.input(this), channel);
    }

    @Override protected void onStop() {
        if (view != null) {
            view.removeCallbacks(timeout);
            view.setCallback(null);
            view.reset();
        }
        super.onStop();
        finish();
    }
}
