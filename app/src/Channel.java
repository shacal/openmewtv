package fi.rembo.openmewtv;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Channel {
    private static final Pattern NUMBER = Pattern.compile("(\\d+)(?:[.-](\\d+))?");
    static final Comparator<Channel> ORDER = Comparator
            .comparingLong((Channel c) -> c.major)
            .thenComparingLong(c -> c.minor)
            .thenComparing(c -> c.number, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(c -> c.name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(c -> c.input)
            .thenComparingLong(c -> c.id);

    final long id;
    final String input, number, name, logoKey;
    private final long major, minor;

    Channel(long id, String input, String number, String name) {
        this(id, input, number, name, "");
    }

    Channel(long id, String input, String number, String name, String logoKey) {
        this.logoKey = logoKey;
        this.id = id;
        this.input = input;
        this.number = number == null ? "" : number.trim();
        this.name = name == null ? "" : name.trim();
        Matcher match = NUMBER.matcher(this.number);
        boolean numeric = match.matches();
        major = numeric ? part(match.group(1)) : Long.MAX_VALUE;
        minor = numeric && match.group(2) != null ? part(match.group(2)) : -1;
    }

    private static long part(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException overflow) {
            return Long.MAX_VALUE;
        }
    }
}
