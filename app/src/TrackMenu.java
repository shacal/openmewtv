package fi.rembo.openmewtv;

import android.app.Activity;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TrackMenu {
    // A tuner may retain a selected track ID after caption rendering is disabled.
    private boolean captionsDisabled;

    void reset() { captionsDisabled = false; }

    private static String preference(int type) {
        return type == TvTrackInfo.TYPE_AUDIO ? "audio_language" : "caption_language";
    }

    void restore(TvView player, List<TvTrackInfo> tracks) {
        android.content.SharedPreferences prefs = player.getContext().getSharedPreferences("viewing", 0);
        for (int type : new int[]{TvTrackInfo.TYPE_AUDIO, TvTrackInfo.TYPE_SUBTITLE}) {
            String tag = prefs.getString(preference(type), null);
            if (tag == null) continue;
            if (type == TvTrackInfo.TYPE_SUBTITLE && tag.isEmpty()) {
                captionsDisabled = true;
                player.setCaptionEnabled(false);
                continue;
            }
            for (TvTrackInfo track : tracks) {
                if (track.getType() != type || !TrackChoice.sameLanguage(tag, track.getLanguage())) continue;
                if (type == TvTrackInfo.TYPE_SUBTITLE) {
                    captionsDisabled = false;
                    player.setCaptionEnabled(true);
                }
                if (!track.getId().equals(player.getSelectedTrack(type))) player.selectTrack(type, track.getId());
                break;
            }
        }
    }

    void show(Activity owner, TvView player, boolean focusAudio) {
        if (owner.isFinishing() || owner.isDestroyed()) return;

        List<TrackChoice> choices = new ArrayList<>();
        Locale locale = owner.getResources().getConfiguration().getLocales().get(0);
        List<TvTrackInfo> subtitles = player.getTracks(TvTrackInfo.TYPE_SUBTITLE);
        String subtitle = captionsDisabled ? null : player.getSelectedTrack(TvTrackInfo.TYPE_SUBTITLE);
        int focus = 0;
        if (subtitles != null && !subtitles.isEmpty()) {
            choices.add(new TrackChoice(TvTrackInfo.TYPE_SUBTITLE, null,
                    owner.getString(R.string.track_subtitles_off)));
            addTracks(owner, choices, subtitles, locale);
            // Default focus lets OK toggle between Off and the preferred subtitle language.
            if (subtitle == null) {
                focus = 1;
                for (int i = 0; i < subtitles.size(); i++) {
                    String tag = subtitles.get(i).getLanguage();
                    if (TrackChoice.language(tag, locale, "")
                            .equalsIgnoreCase(locale.getDisplayLanguage(locale))) {
                        focus = i + 1;
                        break;
                    }
                }
            }
        }
        int firstAudio = choices.size();
        addTracks(owner, choices, player.getTracks(TvTrackInfo.TYPE_AUDIO), locale);
        if (choices.isEmpty()) {
            TvSheet.message(owner, R.string.tracks, R.string.tracks_empty);
            return;
        }

        String audio = player.getSelectedTrack(TvTrackInfo.TYPE_AUDIO);
        List<TvSheet.Option> options = new ArrayList<>();
        for (TrackChoice choice : choices) {
            boolean caption = choice.type == TvTrackInfo.TYPE_SUBTITLE;
            String section = owner.getString(caption ? R.string.track_subtitle : R.string.track_audio);
            boolean selected = choice.selected(caption ? subtitle : audio);
            if (focusAudio && !caption && (options.size() == firstAudio || selected)) {
                focus = options.size();
            }
            options.add(new TvSheet.Option(section, choice.label, selected));
        }
        TvSheet.show(owner, owner.getString(R.string.tracks), options, focus, index -> {
            TrackChoice choice = choices.get(index);
            List<TvTrackInfo> available = player.getTracks(choice.type);
            android.content.SharedPreferences.Editor edit = owner.getSharedPreferences("viewing", 0).edit();
            if (choice.id == null) edit.putString(preference(choice.type), "");
            else {
                if (available == null) return;
                TvTrackInfo selected = null;
                for (TvTrackInfo t : available) if (choice.id.equals(t.getId())) selected = t;
                if (selected == null) return;
                String tag = selected.getLanguage();
                if (tag == null || tag.isEmpty() || "und".equals(tag)) edit.remove(preference(choice.type));
                else edit.putString(preference(choice.type), tag);
            }
            edit.apply();
            if (choice.type == TvTrackInfo.TYPE_SUBTITLE && choice.id != null) player.setCaptionEnabled(true);
            player.selectTrack(choice.type, choice.id);
            if (choice.type == TvTrackInfo.TYPE_SUBTITLE) {
                captionsDisabled = choice.id == null;
                if (captionsDisabled) player.setCaptionEnabled(false);
            }
        });
    }

    private static void addTracks(Activity owner, List<TrackChoice> choices,
            List<TvTrackInfo> tracks, Locale locale) {
        if (tracks == null || tracks.isEmpty()) return;

        String unknown = owner.getString(R.string.track_unknown_language);
        List<String> names = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        for (TvTrackInfo track : tracks) {
            String name = TrackChoice.language(track.getLanguage(), locale, unknown);
            name = name.substring(0, 1).toUpperCase(locale) + name.substring(1);
            names.add(name);
            counts.merge(name, 1, Integer::sum);
        }
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < tracks.size(); i++) {
            TvTrackInfo track = tracks.get(i);
            String name = names.get(i);
            if (counts.get(name) > 1) {
                int number = seen.merge(name, 1, Integer::sum);
                name = owner.getString(R.string.track_numbered, name, number);
            }
            choices.add(new TrackChoice(track.getType(), track.getId(), name));
        }
    }
}
