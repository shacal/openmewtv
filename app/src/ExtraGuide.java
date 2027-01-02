package fi.rembo.openmewtv;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import static fi.rembo.openmewtv.GuideLayout.*;

/** Optional private build mappings. No channel names, playlists or tune data leave the device. */
final class ExtraGuide {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static volatile Map<String,List<Program>> listings = Collections.emptyMap();
    private static long next;

    static List<Program> listings(Channel channel, long start, long end) {
        List<Program> all = listings.get(channel.logoKey);
        if (all == null) return Collections.emptyList();
        List<Program> result = new ArrayList<>();
        for (Program p : all) if (p.start < end && p.end > start) result.add(p);
        return result;
    }

    static void refresh(Context context, Runnable changed) {
        worker.execute(() -> {
            long now = System.currentTimeMillis();
            if (now < next) return;
            next = Long.MAX_VALUE;
            Map<String,List<String[]>> sources = new LinkedHashMap<>();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open("guide.tsv"), StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null;) {
                    String[] fields = line.split("\t");
                    if (fields.length == 4) sources.computeIfAbsent(fields[3], k -> new ArrayList<>()).add(fields);
                }
            } catch (IOException absent) {
                return; // Normal public build.
            }
            for (Map.Entry<String,List<String[]>> source : sources.entrySet()) {
                String url = source.getKey();
                File path = new File(context.getCacheDir(), "guide-" +
                        UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)));
                AtomicFile cache = new AtomicFile(path);
                boolean loaded = false;
                try (InputStream input = cache.openRead()) {
                    publish(parse(input, source.getValue(), now), changed);
                    loaded = true;
                } catch (Exception absent) {
                    // Retry empty, expired or missing data below.
                }
                long modified = path.lastModified();
                if (loaded && modified <= now && now - modified < 12 * HOUR) {
                    next = Math.min(next, modified + 12 * HOUR);
                    continue;
                }
                try {
                    byte[] data = FinnishGuide.download(url);
                    publish(parse(new ByteArrayInputStream(data), source.getValue(), now), changed);
                    FileOutputStream out = cache.startWrite();
                    try {
                        out.write(data);
                        cache.finishWrite(out);
                    } catch (IOException e) {
                        cache.failWrite(out);
                        throw e;
                    }
                    next = Math.min(next, now + 12 * HOUR);
                } catch (Exception failure) {
                    Log.w("OpenMewTV", "Optional XMLTV unavailable: " + failure.getClass().getSimpleName());
                    next = Math.min(next, now + HOUR);
                }
            }
        });
    }

    private static void publish(Map<String,List<Program>> data, Runnable changed) {
        Map<String,List<Program>> copy = new HashMap<>(listings);
        copy.putAll(data);
        listings = copy;
        changed.run();
    }

    private static Map<String,List<Program>> parse(InputStream input, List<String[]> rows, long now)
            throws Exception {
        Map<String,String> ids = new HashMap<>();
        String language = rows.get(0)[2];
        for (String[] row : rows) ids.put(row[1], row[0]);
        Map<String,List<Program>> result = new HashMap<>();
        BufferedInputStream stream = new BufferedInputStream(input);
        stream.mark(2);
        boolean gzip = stream.read() == 31 && stream.read() == 139;
        stream.reset();
        int[] count = {0};
        try (InputStream xml = gzip ? new GZIPInputStream(stream) : stream) {
            FinnishXml.parse(xml, "-".equals(language) ? "" : language, (id, start, end, title, description) -> {
                String key = ids.get(id);
                if (key == null || start >= end || end <= now - HOUR || start >= now + 170 * HOUR) return;
                if (++count[0] > 16000) throw new IOException("Too many listings");
                List<Program> programs = result.computeIfAbsent(key, k -> new ArrayList<>());
                if (programs.size() < 4096) programs.add(new Program(start, end, title, description, language));
            });
        }
        if (result.isEmpty()) throw new IOException("No applicable listings");
        return result;
    }
}
