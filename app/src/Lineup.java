package fi.rembo.openmewtv;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Only the local presentation changes. The provider row and input always identify a tune. */
final class Lineup {
    private static final Pattern TEST = Pattern.compile("^(test|testi|testikanava|test channel)([ _-]*[0-9]+)?$");
    private static final Pattern HD = Pattern.compile("(?i)\\s+HD$");

    static String key(String name) {
        return HD.matcher(name.trim()).replaceFirst("").trim().toLowerCase(Locale.ROOT);
    }

    static void apply(List<Channel> channels, BufferedReader reader) throws IOException {
        Map<String, String[]> aliases = new HashMap<>();
        for (String line; (line = reader.readLine()) != null;) {
            if (line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] fields = line.split("\\t");
            if (fields.length < 3 || ChannelNumber.parseChannelNumber(fields[0]) == null) continue;
            for (int i = 2; i < fields.length; i++) aliases.put(key(fields[i]), fields);
        }
        List<Channel> ordered = new ArrayList<>(channels);
        ordered.sort(Channel.ORDER);
        ordered.sort(java.util.Comparator.comparing(c -> !HD.matcher(c.name).find()));
        Set<String> used = new HashSet<>();
        List<Channel> result = new ArrayList<>();
        List<Channel> rest = new ArrayList<>();
        for (Channel c : ordered) {
            String name = key(c.name);
            if (TEST.matcher(name).matches()) continue;
            String[] rule = aliases.get(name);
            if (rule == null || !used.add(rule[0])) {
                rest.add(c);
                continue;
            }
            result.add(new Channel(c.id, c.input, rule[0], c.name, rule[1]));
        }
        int next = 100;
        for (Channel c : rest) {
            String n = c.number;
            if (ChannelNumber.parseChannelNumber(n) == null || !used.add(n)) {
                while (!used.add(Integer.toString(next))) next++;
                n = Integer.toString(next++);
            }
            String[] rule = aliases.get(key(c.name));
            result.add(new Channel(c.id, c.input, n, c.name, rule == null ? "" : rule[1]));
        }
        channels.clear();
        channels.addAll(result);
    }
}
