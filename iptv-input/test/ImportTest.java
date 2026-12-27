package fi.rembo.etvinput;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

final class ImportTest {
    private static List<Playlist> parse(String text) {
        return YamlChannels.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void reject(String text) {
        try {
            parse(text);
            throw new AssertionError();
        } catch (IllegalArgumentException expected) {}
    }

    public static void main(String[] args) throws Exception {
        String example = Files.readString(Paths.get("../../tools/iptv-config/channels.example.yaml"));
        assert parse(example).size() == 2;
        String yaml = "version: 1\nchannels:\n  - id: a\n    number: 904\n    name: Ääni\n"
                + "    url: https://tv.example/live.m3u8\n";
        assert parse(yaml).size() == 1;
        assert parse("{version: 1, channels: [{id: '123', number: 904, name: 'TV 1', "
                + "url: https://tv.example/live.m3u8}]}").size() == 1;
        for (String id : List.of("123","true","null","hls-demo","!!str hi","&a bad","*a","1e3","0x01"))
            reject(yaml.replace("id: a", "id: " + id));
        for (String number : List.of("999","903","10000","'904'","0x388","904.0"))
            reject(yaml.replace("904", number));
        for (String bad : List.of("http://tv.example/live.m3u8","https://127.0.0.1/a.m3u8",
                "https://tv.example/live.m3u8?secret", "https://tv.local/a.m3u8",
                "https://tv.example/../a.m3u8", "https://user@tv.example/a.m3u8"))
            reject(yaml.replace("https://tv.example/live.m3u8", bad));
        reject(yaml + "---\n" + yaml);
        reject(yaml + "    name: again\n");
        reject(yaml.replace("name:", "extra:"));
        reject(yaml.replace("version: 1", "version: 2"));
        reject(yaml.replace("channels:", "channels: &x"));
        reject(yaml.replace("Ääni", "\"abc\\nxyz\""));
        reject(yaml + yaml.substring(yaml.indexOf("  -")));
        try { YamlChannels.parse(new byte[]{(byte)0xff}); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}

        Context tv = new Context();
        tv.db.rows.add(new String[]{"other", "foreign", "custom:a", "904"});
        Channel.Review cancelled = Channel.review(tv, parse(yaml));
        assert cancelled.added == 1 && cancelled.updated == 0;
        assert tv.db.rows.size() == 1 && tv.prefs.values.isEmpty();
        Channel.Review approved = Channel.review(tv, parse(yaml));
        Uri first = Channel.apply(tv, approved);
        assert first != null && first.id() == 1;
        assert Channel.apply(tv, approved) == null; // stale
        assert Channel.review(tv, parse(yaml)).changes.isEmpty();
        assert Channel.source(tv, first).endsWith("live.m3u8");
        String second = yaml.replace("id: a", "id: b").replace("904", "905").replace("live", "second");
        assert Channel.apply(tv, Channel.review(tv, parse(second))) != null;
        String update = yaml.replace("904","906").replace("Ääni", "Uusi").replace("live","new");
        Map<String,String> before = new HashMap<>(tv.prefs.values);
        Channel.Review plan = Channel.review(tv, parse(update));
        assert plan.updated == 1 && plan.added == 0;
        assert plan.streamChanges.equals(List.of(0));
        assert !plan.changes.get(0).contains("https");
        assert tv.prefs.values.equals(before) && tv.db.updates == 0;
        tv.db.failBatch = true;
        assert Channel.apply(tv, plan) == null && tv.db.rows.get(1)[3].equals("904");
        tv.prefs.failCommit = true;
        assert Channel.apply(tv, plan) == null && tv.db.rows.get(1)[4].equals("Ääni");
        assert tv.prefs.values.equals(before);
        assert first.equals(Channel.apply(tv, plan));
        assert Channel.source(tv, first).endsWith("/new.m3u8");
        assert Channel.source(tv, new Uri(2)).endsWith("/second.m3u8");
        assert tv.db.rows.get(0)[0].equals("other");
        try { Channel.review(tv, parse(update.replace("906","905"))); throw new AssertionError(); }
        catch (IllegalStateException expected) {}
        Context empty = new Context();
        empty.prefs.failCommit = true;
        assert Channel.apply(empty, Channel.review(empty, parse(example))) == null;
        assert empty.db.rows.stream().allMatch(Objects::isNull) && empty.prefs.values.isEmpty();
    }
}
