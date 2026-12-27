package fi.rembo.openmewtv;

import java.util.Locale;
import java.util.Objects;

final class TrackChoice {
    final int type;
    final String id;
    final String label;

    TrackChoice(int type, String id, String label) {
        this.type = type;
        this.id = id;
        this.label = label;
    }

    boolean selected(String currentId) {
        return Objects.equals(id, currentId);
    }

    static boolean sameLanguage(String preferred, String candidate) {
        if (preferred == null || candidate == null) return false;
        String first = language(preferred, Locale.ENGLISH, "");
        return !first.isEmpty() && first.equals(language(candidate, Locale.ENGLISH, ""));
    }

    static String language(String tag, Locale displayLocale, String fallback) {
        if (tag == null) return fallback;
        Locale track = Locale.forLanguageTag(tag.trim().replace('_', '-'));
        String code = track.getLanguage();
        if (code.isEmpty() || code.equals("und")) return fallback;

        // Broadcast inputs often supply ISO 639-2 codes such as fin and swe.
        if (code.length() == 3) {
            for (String shortCode : Locale.getISOLanguages()) {
                Locale candidate = new Locale(shortCode);
                if (candidate.getISO3Language().equals(code)) {
                    track = candidate;
                    break;
                }
            }
        }
        return track.getDisplayName(displayLocale);
    }
}
