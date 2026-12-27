package fi.rembo.openmewtv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ChannelFilter {
    final Set<String> favorites;
    final Set<String> hidden;
    boolean onlyFavorites;
    final java.util.Map<String, Integer> ranks = new java.util.HashMap<>();

    void sort(List<Channel> channels) {
        channels.sort(java.util.Comparator.comparingInt((Channel c) ->
                ranks.getOrDefault(key(c), Integer.MAX_VALUE)).thenComparing(Channel.ORDER));
    }

    void move(List<Channel> channels, Channel channel, int step) {
        int from = channels.indexOf(channel);
        int to = from + step;
        if (from < 0 || to < 0 || to >= channels.size()) return;
        java.util.Collections.swap(channels, from, to);
        ranks.clear();
        for (int i = 0; i < channels.size(); i++) ranks.put(key(channels.get(i)), i);
    }

    ChannelFilter(Set<String> favorites, Set<String> hidden, boolean onlyFavorites) {
        this.favorites = new HashSet<>(favorites);
        this.hidden = new HashSet<>(hidden);
        this.onlyFavorites = onlyFavorites;
    }

    static String key(Channel c) {
        return c.input.length() + ":" + c.input + ":" + c.id + ":" + c.name;
    }

    boolean toggleHidden(List<Channel> all, Channel channel) {
        String target = key(channel);
        if (hidden.remove(target)) return true;
        for (Channel other : all) {
            String id = key(other);
            if (!target.equals(id) && !hidden.contains(id)) return hidden.add(target);
        }
        return false;
    }

    List<Channel> visible(List<Channel> all) {
        List<Channel> result = new ArrayList<>();
        for (Channel c : all) {
            if (!hidden.contains(key(c))) result.add(c);
        }
        // A rescan may have removed every previously visible channel.
        if (result.isEmpty() && !all.isEmpty()) {
            for (Channel c : all) hidden.remove(key(c));
            result.addAll(all);
        }
        if (onlyFavorites) {
            List<Channel> selected = new ArrayList<>();
            for (Channel c : result) {
                if (favorites.contains(key(c))) selected.add(c);
            }
            if (!selected.isEmpty()) result = selected;
        }
        sort(result);
        return result;
    }
}
