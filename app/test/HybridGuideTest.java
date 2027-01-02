package fi.rembo.openmewtv;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import fi.rembo.openmewtv.GuideLayout.Program;

public final class HybridGuideTest {
    public static void main(String[] args) throws Exception {
        Program live = new Program(60000, 1860000, "News", "", null);
        Program match = new Program(0, 1800000, "NEWS", "Kuvaus", "fi");
        Program next = new Program(1860000, 3600000, "Next", "", "fi");
        List<Program> merged = HybridGuide.merge(Collections.singletonList(live),
                Arrays.asList(next, match));
        assert merged.size() == 2;
        Program first = merged.get(0);
        assert first.start == live.start && first.end == live.end;
        assert first.description.equals("Kuvaus") && first.finnish;
        assert merged.get(1) == next;
        assert live.description.isEmpty();
        Program other = new Program(60000, 1860000, "Breaking news", "Live", null);
        Program empty = new Program(60000, 1860000, null, null, null);
        Program station = new Program(60000, 1860000, "Show", "Details", null);
        assert HybridGuide.merge(Arrays.asList(other), Arrays.asList(station)).get(0) == other;
        assert HybridGuide.merge(Arrays.asList(empty), Arrays.asList(station)).get(0).title.equals("Show");
        assert HybridGuide.merge(Arrays.asList(station), Collections.emptyList()).get(0) == station;
        assert HybridGuide.merge(Collections.emptyList(), Arrays.asList(station)).get(0) == station;
        Program overlap = new Program(1800000, 3600000, "Other", "Wrong episode", null);
        assert HybridGuide.merge(Arrays.asList(live), Arrays.asList(overlap)).size() == 1;
        Program early = new Program(0,60000,"Earlier","",null);
        List<GuideLayout.Entry> row = GuideLayout.entries(HybridGuide.merge(
                Arrays.asList(live), Arrays.asList(next, early)), 0, 3600000);
        assert row.size() == 3 && row.get(0).program == early && row.get(2).program == next;

        String input = "<tv><programme channel='demo' start='20270101000000 +0000' stop='20270101003000 +0000'>"
                + "<title lang='sv'>Svenska</title><title lang='et'>Uudised</title><title>News</title>"
                + "<desc lang='et'>Kirjeldus</desc></programme></tv>";
        List<String> texts = new ArrayList<>();
        for (String lang : new String[]{"fi", "et", ""}) {
            FinnishXml.parse(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), lang,
                    (id, s, e, title, description) -> texts.add(title + "/" + description));
        }
        assert texts.equals(Arrays.asList("Uudised/Kirjeldus", "News/"));
    }
}
