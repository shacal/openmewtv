package fi.rembo.openmewtv;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ChannelFilterTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        Channel a = new Channel(1, "tv", "2", "Two");
        Channel b = new Channel(2, "tv", "10", "Ten");
        List<Channel> all = Arrays.asList(b, a);
        String key = ChannelFilter.key(a);
        check(key.equals(ChannelFilter.key(new Channel(1, "tv", "7", "Two"))));
        check(!key.equals(ChannelFilter.key(new Channel(1, "other", "2", "Two"))));
        check(!key.equals(ChannelFilter.key(new Channel(2, "tv", "2", "Two"))));
        check(!key.equals(ChannelFilter.key(new Channel(1, "tv", "2", "New"))));

        ChannelFilter filter = new ChannelFilter(Collections.singleton(key),
                Collections.emptySet(), false);
        check(filter.visible(all).equals(Arrays.asList(a, b)));
        check(all.get(0) == b);
        filter.onlyFavorites = true;
        check(filter.visible(all).equals(Collections.singletonList(a)));
        check(filter.toggleHidden(all, a));
        check(filter.visible(all).equals(Collections.singletonList(b)));
        check(!filter.toggleHidden(all, b));
        check(filter.toggleHidden(all, a));
        check(filter.visible(all).equals(Collections.singletonList(a)));
        filter.favorites.remove(key);
        check(filter.visible(all).equals(Arrays.asList(a, b)));

        List<Channel> ordered = filter.visible(all);
        filter.move(ordered, b, -1);
        check(filter.visible(all).equals(Arrays.asList(b, a)));
        filter.move(ordered, b, -1);
        check(filter.visible(all).equals(ordered));
        filter.move(ordered, b, 1);
        check(filter.visible(all).equals(Arrays.asList(a, b)));

        ChannelFilter stale = new ChannelFilter(Collections.singleton("gone"),
                Collections.singleton(key), true);
        List<Channel> one = Collections.singletonList(a);
        check(stale.visible(one).equals(one));
        check(!stale.toggleHidden(one, a));
        check(stale.visible(Collections.emptyList()).isEmpty());
        System.out.println("ChannelFilterTest passed");
    }
}
