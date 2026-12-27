package fi.rembo.openmewtv;

import java.time.*;

public class GuideDaysTest {
    public static void main(String[] args) {
        ZoneId zone = ZoneId.of("Europe/Helsinki");
        for (int month : new int[]{3, 10}) {
            long now = LocalDate.of(2026, month, month == 3 ? 28 : 24)
                    .atTime(23, 58).atZone(zone).toInstant().toEpochMilli();
            GuideDays days = new GuideDays(now, zone);
            assert days.index(now) == 0;
            assert days.edges[2] - days.edges[1] == (month == 3 ? 23 : 25) * GuideLayout.HOUR;
            assert days.index(days.edges[7] - 1) == 6;
            assert days.index(days.edges[7]) == -1;
            WatchPlan plan = new WatchPlan();
            Channel a = new Channel(1, "input", "1", "A");
            Channel b = new Channel(2, "input", "2", "B");
            assert plan.toggle(a, now + 30000);
            assert plan.next() - WatchPlan.NOTICE == now;
            assert plan.toggle(b, now + 30000);
            assert !plan.marked(a, now + 30000);
            assert !plan.toggle(b, now + 30000);
            assert plan.next() == Long.MAX_VALUE;
            plan.toggle(a, now + 100);
            plan.discardMissed(now + 101);
            assert plan.events.isEmpty();
        }
    }
}
