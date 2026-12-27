package fi.rembo.openmewtv;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

final class GuideDays {
    final long[] edges = new long[8];

    GuideDays(long now, ZoneId zone) {
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        for (int i = 0; i < edges.length; i++)
            edges[i] = today.plusDays(i).atStartOfDay(zone).toInstant().toEpochMilli();
        edges[0] = now - now % GuideLayout.STEP;
    }

    int index(long time) {
        for (int i = 0; i < 7; i++)
            if (edges[i] <= time && time < edges[i + 1]) return i;
        return -1;
    }
}
