package fi.rembo.etvinput;

import android.content.Context;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Playlist {
    static final String DEMO = "hls-demo";
    static final String TVG_ID = "[A-Za-z0-9][A-Za-z0-9.@_-]{0,63}";
    private static final Pattern ENTRY = Pattern.compile(
            "#EXTINF:-1 tvg-id=\"(" + TVG_ID + ")\" tvg-chno=\"([1-9][0-9]{2,3})\","
            + "([\\p{L}0-9][\\p{L}0-9 .&'()+_-]{0,63})");
    private static final Pattern URL = Pattern.compile(
            "https://[a-z0-9.-]{3,253}/[A-Za-z0-9_./-]{1,256}\\.m3u8");

    final String id, number, name, url;

    private Playlist(String id, String number, String name, String url) {
        this.id = id;
        this.number = number;
        this.name = name;
        this.url = url;
    }

    static List<Playlist> defaults(Context context) {
        return Collections.singletonList(new Playlist(DEMO, "999", context.getString(R.string.hls_demo),
                "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_4x3/bipbop_4x3_variant.m3u8"));
    }

    static boolean validUrl(String url) {
        if (!URL.matcher(url).matches() || url.contains("/.") || url.substring(8).contains("//")) return false;
        String host = URI.create(url).getHost();
        return host != null && host.matches(".+\\.[a-z]{2,63}")
                && !host.matches(".*\\.(localhost|local|internal|home|lan|arpa)");
    }

    static List<Playlist> parse(String encoded) {
        if (encoded == null || encoded.length() > 32768) throw new IllegalArgumentException();
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (!Base64.getEncoder().encodeToString(bytes).equals(encoded)) throw new IllegalArgumentException();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException invalid) {
            throw new IllegalArgumentException();
        }
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        int end = lines.length;
        if (lines[end - 1].isEmpty()) end--;
        if (!"#EXTM3U".equals(lines[0]) || end < 3 || end > 129 || end % 2 == 0)
            throw new IllegalArgumentException();
        List<Playlist> entries = new ArrayList<>();
        Set<String> ids = new HashSet<>(), numbers = new HashSet<>(), urls = new HashSet<>();
        for (int i = 1; i < end; i += 2) {
            Matcher entry = ENTRY.matcher(lines[i]);
            String url = lines[i + 1];
            if (!entry.matches() || !validUrl(url) || !urls.add(url)
                    || Integer.parseInt(entry.group(2)) < 904 || !numbers.add(entry.group(2))
                    || !ids.add(entry.group(1)) || entry.group(3).endsWith(" "))
                throw new IllegalArgumentException();
            entries.add(new Playlist("custom:" + entry.group(1), entry.group(2), entry.group(3), url));
        }
        return entries;
    }
}
