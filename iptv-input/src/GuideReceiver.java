package fi.rembo.etvinput;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.media.tv.TvContract.Channels;
import android.media.tv.TvContract.Programs;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class GuideReceiver extends BroadcastReceiver {
    private static final Executor WORKER = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        boolean ordered = isOrderedBroadcast();
        if (ordered) setResult(Activity.RESULT_CANCELED, null, null);
        if (!"fi.rembo.etvinput.GUIDE".equals(intent.getAction())
                || !new ComponentName(context, GuideReceiver.class).equals(intent.getComponent())) return;
        PendingResult result = goAsync();
        WORKER.execute(() -> {
            try {
                ArrayList<Listing> listings = parse(intent.getStringExtra("guide_b64"));
                // Serialize resolution and writes with Channel.register and Channel.remove.
                synchronized (Channel.class) {
                    publish(context, listings);
                }
                if (ordered) result.setResult(Activity.RESULT_OK, "count=" + listings.size(), null);
            } catch (Exception invalid) {
                // Keep the canceled result. Payloads and provider errors may contain private data.
            } finally {
                result.finish();
            }
        });
    }

    private static final class Listing {
        String id, title, description;
        Long start, end;

        Listing(JsonReader reader) throws IOException {
            reader.beginObject();
            Set<String> fields = new HashSet<>();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if (!fields.add(name)) throw new IllegalArgumentException();
                switch (name) {
                    case "id": id = string(reader); break;
                    case "title": title = string(reader); break;
                    case "description": description = string(reader); break;
                    case "start": start = millis(reader); break;
                    case "end": end = millis(reader); break;
                    default: throw new IllegalArgumentException();
                }
            }
            reader.endObject();
            if (id == null || !id.matches(Playlist.TVG_ID) || title == null || title.trim().isEmpty()
                    || description == null || start == null || end == null || end <= start)
                throw new IllegalArgumentException();
        }

        private static String string(JsonReader reader) throws IOException {
            if (reader.peek() != JsonToken.STRING) throw new IllegalArgumentException();
            return reader.nextString();
        }

        private static long millis(JsonReader reader) throws IOException {
            if (reader.peek() != JsonToken.NUMBER) throw new IllegalArgumentException();
            return Long.parseLong(reader.nextString());
        }
    }

    private static ArrayList<Listing> parse(String encoded) throws IOException {
        if (encoded == null || encoded.length() > 32768) throw new IllegalArgumentException();
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (!Base64.getEncoder().encodeToString(bytes).equals(encoded)) throw new IllegalArgumentException();
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        ArrayList<Listing> listings = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.beginArray();
            while (reader.hasNext()) {
                if (listings.size() == 40) throw new IllegalArgumentException();
                Listing item = new Listing(reader);
                if (!keys.add(item.id + ":" + item.start)) throw new IllegalArgumentException();
                listings.add(item);
            }
            reader.endArray();
            if (listings.isEmpty() || reader.peek() != JsonToken.END_DOCUMENT)
                throw new IllegalArgumentException();
        }
        return listings;
    }

    private static Map<String, Long> channels(Context context) {
        String input = Channel.input(context);
        String[] columns = {Channels._ID, Channels.COLUMN_INPUT_ID, Channels.COLUMN_PACKAGE_NAME,
                Channels.COLUMN_INTERNAL_PROVIDER_ID};
        Map<String, Long> ids = new HashMap<>();
        try (Cursor rows = context.getContentResolver().query(
                TvContract.buildChannelsUriForInput(input), columns, null, null, null)) {
            if (rows == null) throw new IllegalStateException();
            while (rows.moveToNext()) {
                if (!input.equals(rows.getString(1)) || !context.getPackageName().equals(rows.getString(2)))
                    continue;
                String id = rows.getString(3);
                if (ids.containsKey(id)) ids.put(id, null);
                else ids.put(id, rows.getLong(0));
            }
        }
        return ids;
    }

    private static void publish(Context context, ArrayList<Listing> listings) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        Map<String, Long> ids = channels(context);
        Set<Long> verified = new HashSet<>();
        ArrayList<ContentProviderOperation> operations = new ArrayList<>();
        for (Listing item : listings) {
            // Earlier installations may use bare provider IDs. Never guess on a collision.
            String key = "custom:" + item.id;
            if (ids.containsKey(key) && ids.containsKey(item.id)) throw new IllegalArgumentException();
            Long channel = ids.get(ids.containsKey(key) ? key : item.id);
            if (channel == null || channel <= 0) throw new IllegalArgumentException();
            if (verified.add(channel) && Channel.source(context, TvContract.buildChannelUri(channel)) == null)
                throw new IllegalArgumentException();

            Uri existing = findProgram(context, channel, item.start);
            ContentValues values = new ContentValues();
            values.put(Programs.COLUMN_END_TIME_UTC_MILLIS, item.end);
            values.put(Programs.COLUMN_TITLE, item.title);
            values.put(Programs.COLUMN_SHORT_DESCRIPTION, item.description);
            if (existing == null) {
                values.put(Programs.COLUMN_CHANNEL_ID, channel);
                values.put(Programs.COLUMN_START_TIME_UTC_MILLIS, item.start);
                operations.add(ContentProviderOperation.newInsert(Programs.CONTENT_URI)
                        .withValues(values).build());
            } else {
                operations.add(ContentProviderOperation.newUpdate(existing)
                        .withValues(values).withExpectedCount(1).build());
            }
        }
        resolver.applyBatch(TvContract.AUTHORITY, operations);
    }

    private static Uri findProgram(Context context, long channel, long start) {
        String[] columns = {Programs._ID, Programs.COLUMN_CHANNEL_ID, Programs.COLUMN_PACKAGE_NAME,
                Programs.COLUMN_START_TIME_UTC_MILLIS};
        Uri match = null;
        try (Cursor rows = context.getContentResolver().query(
                TvContract.buildProgramsUriForChannel(channel, start, start + 1), columns, null, null, null)) {
            if (rows == null) throw new IllegalStateException();
            while (rows.moveToNext()) {
                if (rows.getLong(1) != channel || rows.getLong(3) != start) continue;
                if (match != null || !context.getPackageName().equals(rows.getString(2))
                        || rows.getLong(0) <= 0) throw new IllegalStateException();
                match = TvContract.buildProgramUri(rows.getLong(0));
            }
        }
        return match;
    }
}
