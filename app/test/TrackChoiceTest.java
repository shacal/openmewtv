package fi.rembo.openmewtv;

import java.util.Locale;

public final class TrackChoiceTest {
    public static void main(String[] args) {
        TrackChoice off = new TrackChoice(2, null, "off");
        TrackChoice subtitle = new TrackChoice(2, "sub-1", "first");
        check(off.selected(null));
        check(!off.selected("sub-1"));
        check(!subtitle.selected(null));
        check(subtitle.selected(new String("sub-1")));
        check(!subtitle.selected("sub-2"));

        for (String tag : new String[] {null, "", " ", "und", "??"}) {
            check("unknown".equals(TrackChoice.language(tag, Locale.ENGLISH, "unknown")));
        }
        check("Finnish".equals(TrackChoice.language(" FIN ", Locale.ENGLISH, "?")));
        check("ruotsi".equals(TrackChoice.language("swe", new Locale("fi"), "?")));
        check(Locale.US.getDisplayName(Locale.ENGLISH).equals(
                TrackChoice.language("en_US", Locale.ENGLISH, "?")));
        check(TrackChoice.sameLanguage("fi", "fin"));
        check(!TrackChoice.sameLanguage("fi", "swe"));
        check(!TrackChoice.sameLanguage("und", null));
        System.out.println("TrackChoiceTest passed");
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
