package fi.rembo.openmewtv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import fi.rembo.openmewtv.GuideLayout.Program;

/** Merge a single station at a time. Never move a provider event or invent a timer boundary. */
final class HybridGuide {
    private HybridGuide() {}

    static List<Program> merge(List<Program> provider, List<Program> xml) {
        List<Program> result = new ArrayList<>();
        for (Program p : provider) if (p.end > p.start) result.add(p);
        result.sort(Comparator.comparingLong(p -> p.start));
        if (xml.isEmpty()) return result;
        List<Program> extra = new ArrayList<>(xml);
        extra.sort(Comparator.comparingLong(p -> p.start));
        int size = result.size(), first = 0;
        for (Program x : extra) {
            if (x.end <= x.start || x.title.isEmpty()) continue;
            while (first < size && result.get(first).end <= x.start) first++;
            boolean overlaps = false;
            for (int i = first; i < size; i++) {
                Program p = result.get(i);
                if (p.start >= x.end) break;
                if (p.end <= x.start) continue;
                overlaps = true;
                boolean exact = p.start == x.start && p.end == x.end;
                boolean same = x.title.equalsIgnoreCase(p.title);
                // A short overlap at a boundary is not a match. Keep conflicting
                // programmes intact even if a stale feed has the same time slot.
                if (!(exact && p.title.isEmpty()) && !(same &&
                        Math.abs(p.start - x.start) <= 120000 && Math.abs(p.end - x.end) <= 120000 &&
                        Math.min(p.end,x.end) - Math.max(p.start,x.start) >= (p.end-p.start)/2)) continue;
                String desc = p.description;
                if (!x.description.isEmpty() && (desc.isEmpty() || x.finnish && !p.finnish ||
                        x.finnish == p.finnish && x.description.length() > desc.length())) desc = x.description;
                result.set(i, new Program(p.start, p.end, x.finnish || p.title.isEmpty() ? x.title : p.title,
                        desc, p.finnish || x.finnish ? "fi" : null));
            }
            if (!overlaps) result.add(x);
        }
        return result;
    }
}
