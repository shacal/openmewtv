package fi.rembo.openmewtv;

import static fi.rembo.openmewtv.GuideLayout.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class GuideLayoutTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static Program event(long start, long end) {
        return new Program(start, end, "Title", null, null);
    }

    public static void main(String[] args) {
        List<Entry> empty = entries(Collections.emptyList(), 10, 90);
        check(empty.size() == 1 && empty.get(0).program == null, "empty schedule");
        check(empty.get(0).contains(10) && !empty.get(0).contains(90), "half-open bounds");

        Program fallback = new Program(20, 40, "Fallback", "Text", "sv");
        for (String tag : Arrays.asList("fi", "FI-fi", "swe, fin")) {
            Program preferred = new Program(20, 40, "Preferred", "", tag);
            List<Entry> row = entries(Arrays.asList(event(80, 120), fallback, event(55, 55),
                    event(30, 50), preferred, event(21, 29), event(58, 52), event(0, 15)), 10, 90);
            check(row.size() == 6, "duplicate and invalid filtering");
            check(row.get(0).start == 10 && row.get(0).program.start == 0, "clip left");
            check(row.get(1).program == null && row.get(1).end == 20, "gap");
            check(row.get(2).program.title.equals("Preferred")
                    && row.get(2).program.description.equals("Text"), "Finnish and fallback");
            check(row.get(3).start == 40 && row.get(3).end == 50, "overlap");
            check(row.get(5).end == 90, "clip right");
            check(focus(row, 20, 21) == row.get(2), "current at boundary");
            check(focus(row, 14, 48) == row.get(2), "widest enclosed");
            check(focus(row, 38, 46) == row.get(3), "largest partial overlap");
            check(focus(row, 90, 91) == null, "outside");
        }
        int total = 0;
        for (long i = 0; i < 60; i++) total += pixels(i * 60000, (i + 1) * 60000, 437);
        check(total == 437, "fractional widths tile exactly");
    }
}
