package fi.rembo.openmewtv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class ChannelEditor {
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("channel_editor", Context.MODE_PRIVATE);
    }

    private static ChannelFilter load(Context context) {
        SharedPreferences p = prefs(context);
        ChannelFilter filter = new ChannelFilter(p.getStringSet("favorites", Collections.emptySet()),
                p.getStringSet("hidden", Collections.emptySet()),
                p.getBoolean("only_favorites", false));
        order(context).getAll().forEach((key, rank) -> filter.ranks.put(key, (Integer) rank));
        return filter;
    }

    private static SharedPreferences order(Context context) {
        return context.getSharedPreferences("channel_order", Context.MODE_PRIVATE);
    }

    static List<Channel> visible(Context context, List<Channel> all) {
        return load(context).visible(all);
    }

    static boolean favorite(Context context, Channel channel) {
        return prefs(context).getStringSet("favorites", Collections.emptySet())
                .contains(ChannelFilter.key(channel));
    }

    static void show(Activity owner, List<Channel> all, Channel highlighted, Runnable changed) {
        ChannelFilter filter = load(owner);
        filter.visible(all); // Recover stale hidden entries before displaying their state.
        List<Channel> channels = new ArrayList<>(all);
        filter.sort(channels);
        String[] items = new String[channels.size() + 1];
        items[0] = owner.getString(filter.onlyFavorites
                ? R.string.show_non_favorites : R.string.only_favorites);
        int focus = 0;
        for (int i = 0; i < channels.size(); i++) {
            Channel c = channels.get(i);
            String key = ChannelFilter.key(c);
            String label = owner.getString(R.string.station, c.number,
                    c.name.isEmpty() ? owner.getString(R.string.unnamed) : c.name);
            if (filter.favorites.contains(key)) label = "★ " + label;
            if (filter.hidden.contains(key)) label = owner.getString(R.string.hidden_channel, label);
            items[i + 1] = label;
            if (highlighted != null && key.equals(ChannelFilter.key(highlighted))) focus = i + 1;
        }
        TvSheet.show(owner, owner.getString(R.string.edit_channels), items, focus, index -> {
            if (index == 0) {
                filter.onlyFavorites = !filter.onlyFavorites;
                save(owner, filter, changed);
            } else {
                edit(owner, channels, channels.get(index - 1), items[index], filter, changed);
            }
        });
    }

    private static void edit(Activity owner, List<Channel> all, Channel channel, String title,
                             ChannelFilter filter, Runnable changed) {
        String key = ChannelFilter.key(channel);
        String[] actions = {
            owner.getString(filter.favorites.contains(key)
                    ? R.string.remove_favorite : R.string.add_favorite),
            owner.getString(filter.hidden.contains(key)
                    ? R.string.unhide_channel : R.string.hide_channel),
            owner.getString(R.string.move_up), owner.getString(R.string.move_down)
        };
        TvSheet.show(owner, title, actions, 0, index -> {
            if (index == 0) {
                if (!filter.favorites.remove(key)) filter.favorites.add(key);
            } else if (index >= 2) {
                filter.move(all, channel, index == 2 ? -1 : 1);
                SharedPreferences.Editor edit = order(owner).edit().clear();
                filter.ranks.forEach(edit::putInt);
                edit.apply();
                changed.run();
                show(owner, all, channel, changed);
                return;
            } else if (!filter.toggleHidden(all, channel)) {
                Toast.makeText(owner, R.string.last_channel, Toast.LENGTH_SHORT).show();
                return;
            }
            save(owner, filter, changed);
        });
    }

    private static void save(Activity owner, ChannelFilter filter, Runnable changed) {
        prefs(owner).edit().putStringSet("favorites", filter.favorites)
                .putStringSet("hidden", filter.hidden)
                .putBoolean("only_favorites", filter.onlyFavorites).apply();
        changed.run();
    }
}
