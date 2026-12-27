package fi.rembo.openmewtv;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

public final class LineupTest {
    public static void main(String[] args) throws Exception {
        List<Channel> channels = new ArrayList<>(Arrays.asList(
            new Channel(1,"foreign","1","Independent"),
            new Channel(2,"tuner","1501","Yle TV1 HD"),
            new Channel(3,"other","99","HLS Demo"),
            new Channel(4,"tuner","2","Testikanava 4"),
            new Channel(5,"tuner","1","Yle TV1"),
            new Channel(6,"other","99","Contest HD")));
        try (java.io.BufferedReader config = Files.newBufferedReader(Paths.get("app/res/raw/lineup.tsv"))) {
            Lineup.apply(channels, config);
        }
        channels.sort(Channel.ORDER);
        Set<String> numbers = new HashSet<>();
        for (Channel c : channels) if (!numbers.add(c.number)) throw new AssertionError();
        if (channels.size()!=5 || channels.get(0).id!=2 || !channels.get(0).number.equals("1")
                || !channels.get(0).logoKey.equals("yletv1") || !channels.get(1).number.equals("99")
                || !channels.get(1).name.equals("HLS Demo")) throw new AssertionError();
    }
}
