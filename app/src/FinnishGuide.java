package fi.rembo.openmewtv;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.zip.GZIPInputStream;
import static fi.rembo.openmewtv.GuideLayout.*;

final class FinnishGuide {
    private static final String SOURCE = "https://epgshare01.online/epgshare01/epg_ripper_FI1.xml.gz";
    private static final Map<String,String> ids = new HashMap<>();
    static {
        ids.put("YLE.TV1.fi","yletv1");
        ids.put("YLE.TV2.fi","yletv2");
        ids.put("MTV3.fi","mtv3");
        ids.put("Nelonen.fi","nelonen");
        ids.put("Yle.Teema.Fem.fi","yleteema");
        ids.put("MTV.Sub.fi","mtvsub");
        ids.put("TV.5.fi","tv5");
        ids.put("Liv.fi","liv");
        ids.put("JIM.fi","jim");
        ids.put("Kutonen.fi","kutonen");
        ids.put("TLC.fi","tlc");
        ids.put("Star.Channel.fi","star");
        ids.put("MTV.Ava.fi","mtvava");
        ids.put("Hero.fi","hero");
        ids.put("Frii.fi","frii");
    }

    private static volatile Map<String,List<Program>> schedule = Collections.emptyMap();
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static long next;
    static boolean enabled(Context context) {
        return "fi".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    static boolean supported(Channel c) { return ids.containsValue(c.logoKey); }

    static List<Program> listings(Channel c, long start, long end) {
        List<Program> result = new ArrayList<>();
        List<Program> all = schedule.get(c.logoKey);
        if (all != null) {
            for (Program p : all) if (p.start < end && p.end > start) result.add(p);
        }
        return result;
    }

    // One national feed. Never send the channel selection, channel list or viewing history.
    static void refresh(Context context, Runnable changed) {
        File path = new File(context.getCacheDir(), "finland.xml.gz");
        worker.execute(() -> {
            long now = System.currentTimeMillis();
            if (now < next) return;
            next = now + 15 * 60000L;
            AtomicFile cache = new AtomicFile(path);
            if (schedule.isEmpty()) {
                try (InputStream in = cache.openRead()) {
                    schedule = parse(in, now);
                    changed.run();
                } catch (Exception unavailable) {
                    // Empty or expired cache. Refresh below.
                }
            }
            if (!schedule.isEmpty() && path.lastModified() <= now && now - path.lastModified() < 12 * HOUR) {
                next = path.lastModified() + 12 * HOUR;
                return;
            }
            try {
                byte[] compressed = download(SOURCE);
                Map<String,List<Program>> fresh = parse(new ByteArrayInputStream(compressed), now);
                schedule = fresh;
                changed.run();
                FileOutputStream out = cache.startWrite();
                try {
                    out.write(compressed);
                    cache.finishWrite(out);
                    next = now + 12 * HOUR;
                } catch (IOException failed) {
                    cache.failWrite(out);
                }
                Log.i("OpenMewTV", "Finnish listings loaded for " + fresh.size() + " channels");
            } catch (Exception failed) {
                Log.w("OpenMewTV", "Listings unavailable: " + failed.getClass().getSimpleName());
            }
        });
    }

    private static Map<String,List<Program>> parse(InputStream source, long now) throws Exception {
        Map<String,List<Program>> data = new HashMap<>();
        try (GZIPInputStream xml = new GZIPInputStream(source, 32768)) {
            FinnishXml.parse(xml, (id, start, end, title, description) -> {
                String key = ids.get(id);
                if (key == null || end <= now - HOUR || start >= now + 170 * HOUR) return;
                List<Program> row = data.computeIfAbsent(key, k -> new ArrayList<>());
                if (row.size() < 4096) row.add(new Program(start, end, title, description, "fi"));
            });
        }
        if (data.isEmpty()) throw new IOException();
        return data;
    }

    static byte[] download(String source) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(source).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(10000);
        try {
            if (conn.getResponseCode() != 200) throw new IOException();
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (bytes.size() + n > 4194304) throw new IOException();
                    bytes.write(buffer, 0, n);
                }
                return bytes.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }
}
