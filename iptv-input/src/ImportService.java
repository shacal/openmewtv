package fi.rembo.etvinput;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

// Signature-protected, bound only while the TV is reviewing an import.
// Each binding has one pending review. HTTP data never supplies a message code.
public final class ImportService extends Service {
    private HandlerThread thread;

    @Override public IBinder onBind(Intent intent) {
        thread = new HandlerThread("IPTV review");
        thread.start();
        return new Messenger(new Handler(thread.getLooper(), new Handler.Callback() {
            private Channel.Review pending;
            private Messenger reviewer;

            @Override public boolean handleMessage(Message request) {
                if (request.replyTo == null || !"fi.rembo.openmewtv".equals(
                        getPackageManager().getNameForUid(request.sendingUid))) return true;
                Message reply = Message.obtain();
                try {
                    if (request.what == 1 && reviewer == null) {
                        reviewer = request.replyTo;
                        pending = Channel.review(ImportService.this,
                                YamlChannels.parse(request.getData().getByteArray("yaml")));
                        reply.what = 1;
                        reply.arg1 = pending.added;
                        reply.arg2 = pending.updated;
                        Bundle data = new Bundle();
                        data.putStringArrayList("changes", pending.changes);
                        data.putIntegerArrayList("streams", pending.streamChanges);
                        reply.setData(data);
                    } else if (request.what == 2 && request.replyTo.equals(reviewer) && pending != null) {
                        Channel.Review approved = pending;
                        pending = null;
                        if (Channel.apply(ImportService.this, approved) != null) reply.what = 2;
                    }
                } catch (RuntimeException invalid) {
                    pending = null;
                    reply.what = 0;
                }
                try { request.replyTo.send(reply); } catch (RemoteException gone) { pending = null; }
                return true;
            }
        })).getBinder();
    }

    @Override public void onDestroy() {
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }
}
