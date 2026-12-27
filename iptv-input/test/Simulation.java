package fi.rembo.etvinput;

import java.util.*;

class Simulation {
    static String encode(String raw) {
        return Base64.getEncoder().encodeToString(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    static void reject(String encoded) {
        try {
            Playlist.parse(encoded);
            throw new AssertionError();
        } catch (IllegalArgumentException expected) {}
    }

    static void addInstalledChannels(Context context) {
        for (String number : List.of("901", "902")) {
            String id = "installed-" + number;
            Uri uri = new Uri(context.db.rows.size());
            context.db.rows.add(new String[]{"input", "ours", id, number});
            context.prefs.values.put(id, uri + "\nhttps://tv.example/" + number + ".m3u8");
        }
    }

    static void removal(String playlist, String change) {
        Context context = new Context();
        ContentResolver db = context.db;
        String id = "DemoKids.us@SD", key = "custom:" + id;
        db.rows.add(new String[]{"other", "ours", key});
        db.rows.add(new String[]{"input", "foreign", key});
        db.rows.add(new String[]{"input", "ours", null, "42"});
        addInstalledChannels(context);
        assert Channel.initialize(context);
        assert Channel.register(context, Playlist.parse(encode(playlist.replace("demo", id)))) != null;
        db.rows.add(new String[]{"input", "ours", "other", "905"});
        Map<String,String> prefs = context.prefs.values;
        Map<String,String> original = new HashMap<>(prefs);
        InitReceiver receiver = new InitReceiver();
        Intent request = new Intent();
        request.component = new ComponentName(context, InitReceiver.class);
        Runnable reject = () -> {
            receiver.onReceive(context, request);
            assert receiver.result == 0 && receiver.data == null && db.deletes == 0 && db.updates == 0;
        };
        request.row = 6L;
        reject.run();
        request.id = id;
        request.row = null;
        reject.run();
        request.row = 77L;
        reject.run();
        request.row = 5L;
        request.id = Playlist.DEMO;
        reject.run();
        request.row = 6L;
        request.id = key;
        reject.run();
        request.id = id;
        request.value = encode(playlist);
        reject.run();
        request.value = null;
        db.rows.add(db.rows.get(6));
        reject.run();
        db.rows.remove(8);
        prefs.remove(key);
        reject.run();
        prefs.put(key, prefs.get(Playlist.DEMO));
        reject.run();
        prefs.putAll(original);
        for (int i = 0; i < 2; i++) {
            String[] target = db.rows.get(6);
            String saved = target[i];
            target[i] = "foreign";
            reject.run();
            target[i] = saved;
        }
        assert prefs.equals(original);
        db.change = change;
        receiver.onReceive(context, request);
        if (!"none".equals(change)) {
            assert receiver.result == 0 && receiver.data == null && original.equals(prefs);
            return;
        }
        original.remove(key);
        assert receiver.result == -1 && "remaining=5".equals(receiver.data);
        assert prefs.equals(original) && db.rows.get(6) == null && db.deletes == 1;
        receiver.onReceive(context, request);
        assert receiver.result == 0 && receiver.data == null && db.deletes == 1;
    }

    public static void main(String[] args) {
        EtvService service = new EtvService();
        ContentResolver db = service.db;
        db.rows.add(new String[]{"other", "ours", Playlist.DEMO});
        db.rows.add(new String[]{"input", "foreign", Playlist.DEMO});
        db.rows.add(new String[]{"input", "ours", "unrelated", "42"});
        addInstalledChannels(service);
        assert Channel.initialize(service);
        assert Channel.initialize(service);
        assert db.rows.size() == 6 && db.updates == 1;
        db.readFailure = true;
        assert !Channel.initialize(service) && db.rows.size() == 6;
        db.readFailure = false;
        assert Channel.find(service).equals(new Uri(5));
        assert Channel.source(service, new Uri(4)).endsWith("/902.m3u8");
        assert Channel.source(service, new Uri(3)).endsWith("/901.m3u8");
        String url = "https://tv.example/live.m3u8";
        String header = "#EXTM3U\n";
        String pair = "#EXTINF:-1 tvg-id=\"demo\" tvg-chno=\"904\",Demo\n" + url + "\n";
        String valid = header + pair;
        Context occupied = new Context();
        Uri imported = Channel.register(occupied, Playlist.parse(encode(valid.replace("904", "999"))));
        assert imported != null && !Channel.initialize(occupied);
        assert occupied.db.rows.size() == 1 && url.equals(Channel.source(occupied, imported));
        for (String change : List.of("number", "row", "none")) removal(valid, change);
        reject("!");
        reject("A".repeat(32772));
        reject("/w==");
        reject(encode(pair));
        reject(encode(valid + pair));
        reject(encode(valid.replace("904", "901")));
        reject(encode(valid + "#EXTVLCOPT"));
        for (String bad : Arrays.asList("http://tv.example/a.m3u8", url + "?x", url + "#x",
                "https://localhost/a.m3u8", "https://127.0.0.1/a.m3u8", "https://x@tv.example/a.m3u8",
                "https://tv.example/../a.m3u8", "https://tv.example:443/a.m3u8", url + ".txt"))
            reject(encode(valid.replace(url, bad)));
        InitReceiver receiver = new InitReceiver();
        Intent intent = new Intent();
        intent.value = encode(valid);
        receiver.onReceive(service, intent);
        assert receiver.result == 0 && db.rows.size() == 6;
        intent.component = new ComponentName(service, InitReceiver.class);
        intent.value = encode(valid + pair);
        receiver.onReceive(service, intent);
        assert receiver.result == 0 && db.rows.size() == 6 && db.updates == 1;
        intent.value = encode(valid.replace("\n", "\r\n"));
        receiver.onReceive(service, intent);
        assert receiver.result == -1 && url.equals(Channel.source(service, new Uri(6)));
        intent.value = encode(valid.replace("live", "new"));
        receiver.onReceive(service, intent);
        assert db.rows.size() == 7 && Channel.source(service, new Uri(6)).endsWith("/new.m3u8");
        assert Channel.initialize(service) && Channel.source(service, new Uri(6)) != null;
        db.rows.add(db.rows.get(6));
        assert Channel.source(service, new Uri(6)) == null;
        assert Channel.register(service, Playlist.parse(encode(valid))) == null;
        db.rows.set(6, new String[]{"input", "ours", url, "905"});
        assert Channel.source(service, new Uri(7)) == null && Channel.source(service, new Uri(6)) == null;
        assert service.onCreateSession("other") == null;
        TvInputService.Session session = service.onCreateSession("input");
        assert !session.onTune(new Uri(1));
        assert session.onTune(new Uri(5)) && MediaPlayer.last == null;
        Surface invalid = new Surface();
        invalid.valid = false;
        assert !session.onSetSurface(invalid) && MediaPlayer.last == null;
        session.onSetSurface(new Surface());
        MediaPlayer first = MediaPlayer.last;
        session.onTune(new Uri(5));
        MediaPlayer second = MediaPlayer.last;
        first.ready.call(first);
        first.error.call(first, 0, 0);
        first.info.call(first, 3, 0);
        assert first.released && !first.started && !second.released && !session.available;
        session.onSetStreamVolume(0.25f);
        second.ready.call(second);
        assert session.tracks.size() == 2;
        assert !session.onSelectTrack(TvTrackInfo.TYPE_AUDIO, "1");
        assert !session.onSelectTrack(TvTrackInfo.TYPE_AUDIO, "bad");
        assert session.onSelectTrack(TvTrackInfo.TYPE_AUDIO, "0");
        session.onSetCaptionEnabled(true);
        TextView overlay = session.onCreateOverlayView();
        assert session.onSelectTrack(TvTrackInfo.TYPE_SUBTITLE, "1");
        second.timed.call(second, new TimedText());
        assert "test".equals(overlay.value);
        assert session.onSelectTrack(TvTrackInfo.TYPE_SUBTITLE, null);
        assert overlay.value == null;
        assert second.started && second.volume == 0.25f && !session.available;
        second.info.call(second, 3, 0);
        assert session.available;
        session.onSetSurface(null);
        assert second.released && !session.available;
        session.onSetSurface(new Surface());
        MediaPlayer failed = MediaPlayer.last;
        failed.error.call(failed, 0, 0);
        assert failed.released && !session.available;
        Handler.fire();
        MediaPlayer retry = MediaPlayer.last;
        assert retry != failed && retry.url.endsWith("/bipbop_4x3_variant.m3u8");
        retry.ready.call(retry);
        retry.info.call(retry, 3, 0);
        retry.info.call(retry, 701, 0);
        assert !session.available;
        retry.info.call(retry, 702, 0);
        assert session.available && Handler.queue.isEmpty();
        retry.error.call(retry, 0, 0);
        assert retry.released && Handler.queue.isEmpty();
        session.onTune(new Uri(4));
        Handler.fire();
        assert MediaPlayer.last.released;
        session.onTune(new Uri(3));
        assert MediaPlayer.last.url.endsWith("/901.m3u8");
        MediaPlayer pending = MediaPlayer.last;
        session.onRelease();
        pending.ready.call(pending);
        assert Handler.queue.isEmpty();
        assert pending.released && !pending.started && !session.onTune(new Uri(5));
    }
}

record Uri(long id) {}
record ComponentName(Context context, Class<?> service) {
    String flattenToShortString() { return "input"; }
}
class Context {
    static int MODE_PRIVATE = 0;
    SharedPreferences prefs = new SharedPreferences();
    SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
    ContentResolver db = new ContentResolver();
    ContentResolver getContentResolver() { return db; }
    String getPackageName() { return "ours"; }
    String getString(int resource) { return "HLS Demo"; }
}
class R { static class string { static int hls_demo; } }
class Channels {
    static String _ID="id", COLUMN_INPUT_ID="input", COLUMN_PACKAGE_NAME="package",
        COLUMN_INTERNAL_PROVIDER_ID="key", COLUMN_DISPLAY_NUMBER="number",
        COLUMN_DISPLAY_NAME="name", COLUMN_TYPE="type", COLUMN_SERVICE_TYPE="service",
        TYPE_OTHER="other", SERVICE_TYPE_AUDIO_VIDEO="av";
    static Uri CONTENT_URI = new Uri(-1);
}
class TvContract {
    static final String AUTHORITY = "android.media.tv";
    static Uri buildChannelUri(long id) { return new Uri(id); }
    static Uri buildChannelsUriForInput(String input) { assert input.equals("input"); return new Uri(-2); }
}
class ContentValues extends HashMap<String,String> {}
class Cursor implements AutoCloseable {
    int index = -1;
    List<String[]> rows;
    Cursor(List<String[]> rows) { this.rows = rows; }
    boolean moveToNext() {
        while (++index < rows.size()) if (rows.get(index) != null) return true;
        return false;
    }
    long getLong(int col) { return index; }
    String getString(int col) { return rows.get(index).length >= col ? rows.get(index)[col-1] : null; }
    public void close() {}
}
class ContentProviderOperation {
    final String action;
    final Uri uri;
    ContentValues data;
    ContentProviderOperation(String action, Uri uri) { this.action = action; this.uri = uri; }
    static ContentProviderOperation newInsert(Uri uri) { return new ContentProviderOperation("insert", uri); }
    static ContentProviderOperation newUpdate(Uri uri) { return new ContentProviderOperation("update", uri); }
    static ContentProviderOperation newDelete(Uri uri) { return new ContentProviderOperation("delete", uri); }
    ContentProviderOperation withValues(ContentValues values) { data = values; return this; }
    ContentProviderOperation withExpectedCount(int count) { assert count == 1; return this; }
    ContentProviderOperation build() { return this; }
}
class ContentResolver {
    boolean failBatch;
    void applyBatch(String authority, ArrayList<ContentProviderOperation> operations) {
        assert authority.equals(TvContract.AUTHORITY);
        for (ContentProviderOperation op : operations) {
            switch (op.action) {
                case "insert" -> insert(op.uri, op.data);
                case "update" -> update(op.uri, op.data, null, null);
                case "delete" -> rows.set((int)op.uri.id(), null);
            }
            if (failBatch) { failBatch = false; throw new IllegalStateException(); }
        }
    }
    List<String[]> rows = new ArrayList<>();
    boolean readFailure;
    int updates, deletes;
    String change;
    int delete(Uri uri, String selection, String[] args) {
        assert uri.id() == 6 && rows.get(6) != null;
        rows.set(6, null);
        deletes++;
        if ("number".equals(change)) rows.get(3)[3] = "900";
        if ("row".equals(change)) rows.add(rows.set(7, null));
        return 1;
    }
    Cursor query(Uri uri, String[] columns, Object a, Object b, Object c) {
        return readFailure ? null : new Cursor(rows);
    }
    Uri insert(Uri uri, ContentValues row) {
        if (Playlist.DEMO.equals(row.get("key"))) {
            assert "999".equals(row.get("number")) && "HLS Demo".equals(row.get("name"));
        } else {
            assert row.get("key").startsWith("custom:");
        }
        rows.add(new String[]{row.get("input"), "ours", row.get("key"), row.get("number"),
                row.get("name"), row.get("type"), row.get("service")});
        return new Uri(rows.size()-1);
    }
    int update(Uri uri, ContentValues row, Object a, Object b) {
        assert row.size() == 4;
        String[] old = rows.get((int)uri.id());
        rows.set((int)uri.id(), new String[]{old[0], old[1], old[2], row.get("number"),
                row.get("name"), row.get("type"), row.get("service")});
        updates++;
        return 1;
    }
}
class TvInputManager { static int VIDEO_UNAVAILABLE_REASON_BUFFERING=2, VIDEO_UNAVAILABLE_REASON_TUNING=1, VIDEO_UNAVAILABLE_REASON_UNKNOWN=0; }
abstract class TvInputService extends Context {
    abstract Session onCreateSession(String inputId);
    static abstract class Session {
        boolean available;
        Session(Context context) {}
        abstract boolean onTune(Uri uri);
        abstract boolean onSetSurface(Surface surface);
        abstract void onSetStreamVolume(float volume);
        abstract void onRelease();
        List<TvTrackInfo> tracks;
        abstract boolean onSelectTrack(int type, String id);
        abstract TextView onCreateOverlayView();
        void setOverlayViewEnabled(boolean enabled) {}
        void notifyTracksChanged(List<TvTrackInfo> values) { tracks = values; }
        void notifyTrackSelected(int type, String id) {}
        abstract void onSetCaptionEnabled(boolean enabled);
        void notifyVideoAvailable() { available = true; }
        void notifyVideoUnavailable(int reason) { available = false; }
    }
}
class Surface { boolean valid = true; boolean isValid() { return valid; } }
class Gravity { static int BOTTOM=1, CENTER_HORIZONTAL=2; }
class TextView {
    String value;
    TextView(Context context) {}
    void setGravity(int v) {}
    void setPadding(int a,int b,int c,int d) {}
    void setTextColor(int v) {}
    void setShadowLayer(int a,int b,int c,int d) {}
    void setTextSize(int n) {}
    void setText(String s) { value = s; }
}
class TimedText { String getText() { return "test"; } }
class TvTrackInfo {
    static final int TYPE_AUDIO=0, TYPE_SUBTITLE=2;
    static class Builder {
        Builder(int type, String id) {}
        Builder setLanguage(String language) { return this; }
        TvTrackInfo build() { return new TvTrackInfo(); }
    }
}
class MediaPlayer {
    static final int MEDIA_INFO_METADATA_UPDATE = 802;
    record TrackInfo(int getTrackType) {
        static final int MEDIA_TRACK_TYPE_AUDIO=2, MEDIA_TRACK_TYPE_TIMEDTEXT=3;
        String getLanguage() { return "fin"; }
    }
    interface Timed { void call(MediaPlayer p, TimedText text); }
    Timed timed;
    void setOnTimedTextListener(Timed listener) { timed = listener; }
    TrackInfo[] getTrackInfo() { return new TrackInfo[]{new TrackInfo(2), new TrackInfo(3)}; }
    int getSelectedTrack(int type) { return type == 2 ? 0 : 1; }
    void selectTrack(int i) {}
    void deselectTrack(int i) {}
    interface Event { void call(MediaPlayer p); }
    interface Info { boolean call(MediaPlayer p, int what, int extra); }
    static int MEDIA_INFO_VIDEO_RENDERING_START = 3;
    static int MEDIA_INFO_BUFFERING_START=701, MEDIA_INFO_BUFFERING_END=702,
            MEDIA_ERROR_UNSUPPORTED=-1010, MEDIA_ERROR_MALFORMED=-1007;
    String url;
    static MediaPlayer last;
    Event ready;
    Info info, error;
    boolean started, released;
    float volume;
    MediaPlayer() { last = this; }
    void setOnPreparedListener(Event e) { ready = e; }
    void setOnInfoListener(Info e) { info = e; }
    void setOnErrorListener(Info e) { error = e; }
    void setOnCompletionListener(Event e) {}
    void setSurface(Surface s) {}
    void setDataSource(String s) throws java.io.IOException { url = s; }
    void prepareAsync() {}
    void setVolume(float left, float right) { volume = left; }
    void start() { assert !released; started = true; }
    void release() { assert !released; released = true; }
}
class Looper { static Looper getMainLooper() { return null; } }
class Handler {
    static List<Runnable> queue = new ArrayList<>();
    Handler(Looper loop) {}
    void postDelayed(Runnable task, long delay) { queue.add(task); }
    void removeCallbacks(Runnable task) { queue.remove(task); }
    static void fire() { assert queue.size() == 1; queue.remove(0).run(); }
}
class SharedPreferences {
    boolean failCommit;
    Map<String,String> values = new HashMap<>();
    String getString(String key, String fallback) { return values.getOrDefault(key, fallback); }
    Editor edit() { return new Editor(); }
    class Editor {
        Map<String,String> changes = new HashMap<>();
        Set<String> removed = new HashSet<>();
        Editor remove(String key) { removed.add(key); return this; }
        void putString(String key, String value) { changes.put(key, value); }
        boolean commit() {
            removed.forEach(values::remove);
            values.putAll(changes);
            if (failCommit) { failCommit = false; return false; }
            return true;
        }
    }
}
class Activity { static int RESULT_OK = -1, RESULT_CANCELED = 0; }
abstract class BroadcastReceiver {
    int result;
    String data;
    abstract void onReceive(Context context, Intent intent);
    boolean isOrderedBroadcast() { return true; }
    void setResult(int code, String data, Object extras) { result = code; this.data = data; }
}
class Intent {
    ComponentName component;
    String value, id;
    Long row;
    String getAction() { return "fi.rembo.etvinput.INIT"; }
    ComponentName getComponent() { return component; }
    boolean hasExtra(String key) {
        return "playlist_b64".equals(key) ? value != null : "remove_id".equals(key) ? id != null
                : "remove_row".equals(key) && row != null;
    }
    long getLongExtra(String key, long fallback) { return hasExtra(key) ? row : fallback; }
    String getStringExtra(String key) { return "remove_id".equals(key) ? id : value; }
}
