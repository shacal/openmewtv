package fi.rembo.openmewtv;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.PowerManager;
import android.os.RemoteException;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ChannelImport implements ServiceConnection {
    private static final String INPUT = "fi.rembo.etvinput";
    private final Activity owner;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger replies = new Messenger(new Handler(Looper.getMainLooper(), this::reply));
    private final Runnable timeout = () -> end(R.string.iptv_expired);
    private final Runnable refresh;
    private TvSheet sheet;
    private OneShot server;
    private Messenger service;
    private byte[] payload;
    private boolean bound, closed, approving;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    ChannelImport(Activity owner, Runnable refresh) {
        this.owner = owner;
        this.refresh = refresh;
    }

    private InetAddress lan() throws IOException {
        ConnectivityManager manager = owner.getSystemService(ConnectivityManager.class);
        Network active = manager.getActiveNetwork();
        if (active == null) throw new IOException();
        NetworkCapabilities caps = manager.getNetworkCapabilities(active);
        LinkProperties link = manager.getLinkProperties(active);
        if (link == null || caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) throw new IOException();
        for (LinkAddress address : link.getLinkAddresses()) {
            InetAddress ip = address.getAddress();
            if (ip instanceof Inet4Address && ip.isSiteLocalAddress()) return ip;
        }
        throw new IOException();
    }

    void open() {
        if (owner.getPackageManager().checkSignatures(owner.getPackageName(), INPUT)
                != PackageManager.SIGNATURE_MATCH) {
            end(R.string.iptv_failed);
            return;
        }
        show(R.string.iptv_wait, null);
        main.postDelayed(timeout, OneShot.LIFETIME);
        worker.execute(() -> {
            try {
                OneShot listener = new OneShot(lan(), OneShot.LIFETIME,
                        data -> main.post(() -> received(data)));
                main.post(() -> {
                    if (closed) { listener.close(); return; }
                    server = listener;
                    show(R.string.iptv_wait, owner.getString(R.string.iptv_open) + "\n\n"
                            + server.url + "\nAuthorization: Bearer\n" + server.token);
                    worker.execute(listener::listen);
                });
            } catch (IOException | RuntimeException error) {
                main.post(() -> end(R.string.iptv_failed));
            }
        });
    }

    private void replace(TvSheet next) {
        if (sheet != null) sheet.dismiss();
        sheet = next;
        next.setOnDismissListener(dialog -> {
            if (sheet == next) close();
        });
    }

    private void show(int title, String detail) {
        replace(TvSheet.privateMessage(owner, title, detail));
    }

    private void received(byte[] data) {
        if (closed) return;
        server = null;
        if (data == null) { end(R.string.iptv_expired); return; }
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, 15000);
        show(R.string.iptv_check, null);
        payload = data;
        try {
            bound = owner.bindService(new Intent().setClassName(INPUT, INPUT + ".ImportService"),
                    this, Context.BIND_AUTO_CREATE);
            if (!bound) end(R.string.iptv_failed);
        } catch (SecurityException unavailable) {
            end(R.string.iptv_failed);
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        if (closed || payload == null) return;
        service = new Messenger(binder);
        Message request = Message.obtain(null, 1);
        Bundle data = new Bundle();
        data.putByteArray("yaml", payload);
        request.setData(data);
        payload = null;
        send(request);
    }

    private void send(Message request) {
        request.replyTo = replies;
        try { service.send(request); }
        catch (RemoteException unavailable) { end(R.string.iptv_failed); }
    }

    @Override public void onServiceDisconnected(ComponentName name) { end(R.string.iptv_failed); }
    @Override public void onBindingDied(ComponentName name) { end(R.string.iptv_failed); }
    @Override public void onNullBinding(ComponentName name) { end(R.string.iptv_failed); }

    private boolean reply(Message reply) {
        if (closed) return true;
        main.removeCallbacks(timeout);
        if (approving) {
            end(reply.what == 2 ? R.string.iptv_saved : R.string.iptv_failed);
            if (reply.what == 2) refresh.run();
        } else if (reply.what == 1) {
            ArrayList<String> changes = reply.getData().getStringArrayList("changes");
            if (changes == null || changes.isEmpty()) { end(R.string.iptv_same); return true; }
            ArrayList<String> items = new ArrayList<>(Arrays.asList(owner.getString(android.R.string.cancel),
                    owner.getString(R.string.iptv_approve)));
            ArrayList<Integer> streams = reply.getData().getIntegerArrayList("streams");
            for (int i = 0; i < changes.size(); i++) {
                String label = changes.get(i);
                if (streams != null && streams.contains(i)) label += "\n" + owner.getString(R.string.iptv_source);
                items.add(label);
            }
            main.postDelayed(timeout, 120000);
            replace(TvSheet.show(owner, owner.getString(R.string.iptv_review, reply.arg1, reply.arg2),
                    items, 0, index -> {
                if (closed || index != 1 || approving || !owner.getSystemService(PowerManager.class).isInteractive())
                    return;
                approving = true;
                main.removeCallbacks(timeout);
                main.postDelayed(timeout, 15000);
                show(R.string.iptv_applying, null);
                send(Message.obtain(null, 2));
            }));
        } else end(R.string.iptv_invalid);
        return true;
    }

    private void end(int message) {
        if (closed) return;
        close();
        if (!owner.isFinishing()) TvSheet.message(owner, R.string.iptv, message);
    }

    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(timeout);
        if (server != null) server.close();
        worker.shutdownNow();
        if (bound) owner.unbindService(this);
        if (sheet != null) sheet.dismiss();
        server = null;
        sheet = null;
        payload = null;
        service = null;
    }
}
