package fi.rembo.openmewtv;

import java.util.TreeMap;

final class WatchPlan {
    static final long NOTICE = 30000;
    final TreeMap<Long,String> events = new TreeMap<>();

    boolean marked(Channel channel, long start) {
        return ChannelFilter.key(channel).equals(events.get(start));
    }

    boolean toggle(Channel channel, long start) {
        if (marked(channel, start)) {
            events.remove(start);
            return false;
        }
        // Only one channel can be watched at a given start time.
        events.put(start, ChannelFilter.key(channel));
        return true;
    }

    long next() {
        return events.isEmpty() ? Long.MAX_VALUE : events.firstKey();
    }

    void discardMissed(long activeSince) {
        events.headMap(activeSince).clear();
    }
}
