package fi.rembo.etvinput;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CharacterCodingException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.events.*;
import org.yaml.snakeyaml.parser.ParserImpl;
import org.yaml.snakeyaml.reader.StreamReader;

// Consume parser events directly. No object constructors, aliases or implicit YAML 1.1 types.
final class YamlChannels {
    private static final Pattern NON_STRING = Pattern.compile(
            "null|Null|NULL|~|true|True|TRUE|false|False|FALSE|0x[0-9a-fA-F]+|0o[0-7]+"
            + "|[-+]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?"
            + "|[-+]?\\.(?:inf|Inf|INF|nan|NaN|NAN)");
    private final ParserImpl parser;

    private YamlChannels(String text) {
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(65536);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(4);
        options.setAllowDuplicateKeys(false);
        parser = new ParserImpl(new StreamReader(text), options);
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException();
    }

    static List<Playlist> parse(byte[] bytes) {
        require(bytes != null && bytes.length > 0 && bytes.length <= 65536);
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\ufeff")) text = text.substring(1);
            // Accept the 1.2 directive only. Other directives could change scalar semantics.
            if (text.startsWith("%YAML 1.2\n") || text.startsWith("%YAML 1.2\r\n")) {
                text = text.substring(text.indexOf('\n') + 1);
                require(text.startsWith("---"));
            }
            require(!Pattern.compile("(?m)^%").matcher(text).find());
            return new YamlChannels(text).document();
        } catch (CharacterCodingException | RuntimeException invalid) {
            // Parser exceptions may contain a source line. Never forward them.
            throw new IllegalArgumentException();
        }
    }

    private Event take(Event.ID kind) {
        Event e = parser.getEvent();
        require(e != null && e.is(kind));
        if (e instanceof NodeEvent) require(((NodeEvent)e).getAnchor() == null);
        if (e instanceof CollectionStartEvent) require(((CollectionStartEvent)e).getTag() == null);
        return e;
    }

    private String scalar(boolean number) {
        ScalarEvent e = (ScalarEvent)take(Event.ID.Scalar);
        String value = e.getValue();
        require(e.getTag() == null && !value.isEmpty() && value.length() <= 530);
        if (number) {
            require(e.isPlain() && value.matches("[0-9]+"));
            return Integer.toString(Integer.parseInt(value));
        }
        require(!e.isPlain() || !NON_STRING.matcher(value).matches());
        require(value.indexOf('\n') < 0 && value.indexOf('\r') < 0 && value.indexOf('"') < 0);
        return value;
    }

    private List<Playlist> document() {
        take(Event.ID.StreamStart);
        take(Event.ID.DocumentStart);
        take(Event.ID.MappingStart);
        boolean version = false, channels = false;
        StringBuilder playlist = new StringBuilder("#EXTM3U");
        for (int i = 0; i < 2; i++) {
            String key = scalar(false);
            if ("version".equals(key) && !version) {
                require("1".equals(scalar(true)));
                version = true;
            } else {
                require("channels".equals(key) && !channels);
                channels = true;
                take(Event.ID.SequenceStart);
                int count = 0;
                while (!parser.checkEvent(Event.ID.SequenceEnd)) {
                    require(++count <= 64);
                    channel(playlist);
                }
                require(count > 0);
                take(Event.ID.SequenceEnd);
            }
        }
        require(version && channels);
        take(Event.ID.MappingEnd);
        take(Event.ID.DocumentEnd);
        take(Event.ID.StreamEnd);
        return Playlist.parse(Base64.getEncoder().encodeToString(
                playlist.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private void channel(StringBuilder playlist) {
        take(Event.ID.MappingStart);
        Map<String,String> values = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            String key = scalar(false);
            require(key.equals("number") || key.equals("id") || key.equals("name") || key.equals("url"));
            require(values.put(key, scalar(key.equals("number"))) == null);
        }
        take(Event.ID.MappingEnd);
        require(!Playlist.DEMO.equals(values.get("id")) && !"999".equals(values.get("number")));
        playlist.append("\n#EXTINF:-1 tvg-id=\"").append(values.get("id"))
                .append("\" tvg-chno=\"").append(values.get("number"))
                .append("\",").append(values.get("name")).append('\n').append(values.get("url"));
    }
}
