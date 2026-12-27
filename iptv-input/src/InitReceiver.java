package fi.rembo.etvinput;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

public final class InitReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (isOrderedBroadcast()) setResult(Activity.RESULT_CANCELED, null, null);
        if (!"fi.rembo.etvinput.INIT".equals(intent.getAction())
                || !new ComponentName(context, InitReceiver.class).equals(intent.getComponent())) return;
        try {
            if (intent.hasExtra("remove_id") || intent.hasExtra("remove_row")) {
                if (intent.hasExtra("playlist_b64")) return;
                int remaining = Channel.remove(context, intent.getStringExtra("remove_id"),
                        intent.getLongExtra("remove_row", -1));
                if (remaining >= 0 && isOrderedBroadcast())
                    setResult(Activity.RESULT_OK, "remaining=" + remaining, null);
                return;
            }
            Uri first = Channel.register(context, intent.hasExtra("playlist_b64")
                    ? Playlist.parse(intent.getStringExtra("playlist_b64")) : Playlist.defaults(context));
            if (first != null && isOrderedBroadcast()) setResult(Activity.RESULT_OK, first.toString(), null);
        } catch (RuntimeException invalid) {
            // Never log broadcast contents or errors that might contain them.
        }
    }
}
