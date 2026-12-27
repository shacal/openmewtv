package fi.rembo.etvinput;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentProviderOperation;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.media.tv.TvContract.Channels;
import android.net.Uri;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Channel {
    static String input(Context context) {
        return new ComponentName(context, EtvService.class).flattenToShortString();
    }

    private static SharedPreferences registry(Context context) {
        return context.getSharedPreferences("streams", Context.MODE_PRIVATE);
    }

    // Only read metadata. Provider data never supplies a playback source.
    private static Map<String, Uri> rows(Context context, List<Playlist> requested) {
        return rows(context, requested, null);
    }

    private static Map<String, Uri> rows(Context context, List<Playlist> requested,
            Map<Uri, List<String>> snapshot) {
        String input = input(context);
        String[] columns = {Channels._ID, Channels.COLUMN_INPUT_ID, Channels.COLUMN_PACKAGE_NAME,
                Channels.COLUMN_INTERNAL_PROVIDER_ID, Channels.COLUMN_DISPLAY_NUMBER,
                Channels.COLUMN_DISPLAY_NAME, Channels.COLUMN_TYPE, Channels.COLUMN_SERVICE_TYPE};
        Map<String, Uri> result = new HashMap<>();
        try (Cursor rows = context.getContentResolver().query(
                TvContract.buildChannelsUriForInput(input), columns, null, null, null)) {
            if (rows == null) throw new IllegalStateException();
            while (rows.moveToNext()) {
                if (!input.equals(rows.getString(1)) || !context.getPackageName().equals(rows.getString(2)))
                    continue;
                String id = rows.getString(3);
                if (requested != null) {
                    for (Playlist entry : requested) {
                        if (entry.number.equals(rows.getString(4)) && !entry.id.equals(id))
                            throw new IllegalStateException();
                    }
                }
                Uri uri = TvContract.buildChannelUri(rows.getLong(0));
                if (snapshot != null && snapshot.put(uri, Arrays.asList(id, rows.getString(4),
                        rows.getString(5), rows.getString(6), rows.getString(7))) != null)
                    throw new IllegalStateException();
                if (id == null) continue;
                if (result.containsKey(id)) uri = null; // Ambiguous identity.
                result.put(id, uri);
            }
        }
        return result;
    }

    static synchronized Uri find(Context context) {
        return rows(context, null).get(Playlist.DEMO);
    }

    static synchronized String source(Context context, Uri uri) {
        if (uri == null) return null;
        for (Map.Entry<String, Uri> row : rows(context, null).entrySet()) {
            if (!uri.equals(row.getValue())) continue;
            return registeredSource(context, row.getKey(), uri);
        }
        return null;
    }

    private static String registeredSource(Context context, String id, Uri uri) {
        String saved = registry(context).getString(id, "");
        String prefix = uri.toString() + "\n";
        if (!saved.startsWith(prefix)) return null;
        String url = saved.substring(prefix.length());
        return Playlist.validUrl(url) ? url : null;
    }

    static synchronized int remove(Context context, String bareId, long rowId) {
        if (bareId == null || !bareId.matches(Playlist.TVG_ID) || rowId <= 0) return -1;
        String id = "custom:" + bareId;
        Uri target = TvContract.buildChannelUri(rowId);
        Map<Uri, List<String>> expected = new HashMap<>();
        if (!target.equals(rows(context, null, expected).get(id))
                || registeredSource(context, id, target) == null) return -1;
        if (context.getContentResolver().delete(target, null, null) != 1) return -1;
        expected.remove(target);
        Map<Uri, List<String>> actual = new HashMap<>();
        rows(context, null, actual);
        if (!expected.equals(actual) || !registry(context).edit().remove(id).commit()) return -1;
        return actual.size();
    }

    static boolean initialize(Context context) {
        return register(context, Playlist.defaults(context)) != null;
    }

    static final class Review {
        final List<Playlist> entries;
        final Map<Uri,List<String>> before = new HashMap<>();
        final Map<String,String> sources = new HashMap<>();
        final Map<String,Uri> existing;
        final ArrayList<String> changes = new ArrayList<>();
        final ArrayList<Integer> streamChanges = new ArrayList<>();
        final List<Playlist> changed = new ArrayList<>();
        int added, updated;

        Review(Context context, List<Playlist> entries) {
            this.entries = entries;
            existing = rows(context, entries, before);
            for (Playlist entry : entries) {
                Uri uri = existing.get(entry.id);
                if (existing.containsKey(entry.id) && uri == null) throw new IllegalStateException();
                String saved = registry(context).getString(entry.id, null);
                sources.put(entry.id, saved);
                String label = entry.number + "  " + entry.name + "  (" + entry.id.substring(
                        entry.id.startsWith("custom:") ? 7 : 0) + ")";
                if (uri == null) {
                    added++;
                    changes.add("+  " + label);
                } else {
                    List<String> old = before.get(uri);
                    boolean newSource = !(uri + "\n" + entry.url).equals(saved);
                    if (entry.number.equals(old.get(1)) && entry.name.equals(old.get(2)) && !newSource) continue;
                    if (newSource) streamChanges.add(changes.size());
                    updated++;
                    changes.add("↻  " + label);
                }
                changed.add(entry);
            }
        }
    }

    static synchronized Review review(Context context, List<Playlist> entries) {
        return new Review(context, entries);
    }

    static synchronized Uri apply(Context context, Review approved) {
        Review now = review(context, approved.entries);
        if (!now.before.equals(approved.before) || !now.sources.equals(approved.sources)) return null;
        if (now.changes.isEmpty()) return now.existing.get(now.entries.get(0).id);
        return write(context, review(context, now.changed));
    }

    static synchronized Uri register(Context context, List<Playlist> entries) {
        try {
            return write(context, review(context, entries));
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static ContentValues metadata(String number, String name, String type, String service) {
        ContentValues row = new ContentValues();
        row.put(Channels.COLUMN_DISPLAY_NUMBER, number);
        row.put(Channels.COLUMN_DISPLAY_NAME, name);
        row.put(Channels.COLUMN_TYPE, type);
        row.put(Channels.COLUMN_SERVICE_TYPE, service);
        return row;
    }

    private static Uri write(Context context, Review plan) {
        ContentResolver resolver = context.getContentResolver();
        ArrayList<ContentProviderOperation> batch = new ArrayList<>();
        for (Playlist entry : plan.entries) {
            Uri uri = plan.existing.get(entry.id);
            ContentValues row = metadata(entry.number, entry.name, Channels.TYPE_OTHER,
                    Channels.SERVICE_TYPE_AUDIO_VIDEO);
            if (uri == null) {
                row.put(Channels.COLUMN_INPUT_ID, input(context));
                row.put(Channels.COLUMN_INTERNAL_PROVIDER_ID, entry.id);
                batch.add(ContentProviderOperation.newInsert(Channels.CONTENT_URI).withValues(row).build());
            } else {
                batch.add(ContentProviderOperation.newUpdate(uri).withValues(row).withExpectedCount(1).build());
            }
        }
        boolean committing = false;
        try {
            resolver.applyBatch(TvContract.AUTHORITY, batch);
            Map<Uri,List<String>> after = new HashMap<>();
            Map<String,Uri> verified = rows(context, plan.entries, after);
            SharedPreferences.Editor editor = registry(context).edit();
            for (Playlist entry : plan.entries) {
                Uri uri = verified.get(entry.id);
                Uri original = plan.existing.get(entry.id);
                if (uri == null || (original != null && !original.equals(uri))
                        || !entry.number.equals(after.get(uri).get(1))
                        || !entry.name.equals(after.get(uri).get(2))) throw new IllegalStateException();
                editor.putString(entry.id, uri + "\n" + entry.url);
            }
            committing = true;
            if (!editor.commit()) throw new IllegalStateException();
            return verified.get(plan.entries.get(0).id);
        } catch (Exception failed) {
            // Provider and app-private preferences are separate stores. Compensate
            // only the reviewed identities, never replace an entire channel list.
            try {
                if (committing) {
                    SharedPreferences.Editor restore = registry(context).edit();
                    plan.sources.forEach((id, old) -> {
                        if (old == null) restore.remove(id);
                        else restore.putString(id, old);
                    });
                    restore.commit();
                }
            } finally {
                rollback(context, plan);
            }
            return null;
        }
    }

    private static void rollback(Context context, Review plan) {
        try {
            Map<Uri,List<String>> after = new HashMap<>();
            Map<String,Uri> current = rows(context, null, after);
            ArrayList<ContentProviderOperation> undo = new ArrayList<>();
            for (Playlist entry : plan.entries) {
                Uri uri = current.get(entry.id);
                if (uri == null || !entry.number.equals(after.get(uri).get(1))
                        || !entry.name.equals(after.get(uri).get(2))) continue;
                if (!plan.existing.containsKey(entry.id) && !plan.before.containsKey(uri)) {
                    undo.add(ContentProviderOperation.newDelete(uri).withExpectedCount(1).build());
                } else if (uri.equals(plan.existing.get(entry.id)) && !after.get(uri).equals(plan.before.get(uri))) {
                    List<String> old = plan.before.get(uri);
                    undo.add(ContentProviderOperation.newUpdate(uri).withValues(
                            metadata(old.get(1), old.get(2), old.get(3), old.get(4))).withExpectedCount(1).build());
                }
            }
            if (!undo.isEmpty()) context.getContentResolver().applyBatch(TvContract.AUTHORITY, undo);
        } catch (Exception unavailable) {
            // Report failure to the TV even if the provider is no longer reachable.
        }
    }
}
