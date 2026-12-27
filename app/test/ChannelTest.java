package fi.rembo.openmewtv;

import java.util.Arrays;

public final class ChannelTest {
    public static void main(String[] args) {
        Channel[] channels = {
            new Channel(1, "iptv", "999", "HLS Demo"),
            new Channel(2, "dvb", "10", "Ten"),
            new Channel(3, "dvb", "2-10", "Minor ten"),
            new Channel(4, "dvb", "2.3", "Minor three"),
            new Channel(5, "dvb", " 2 ", "Two"),
            new Channel(6, "other", "2", "Another"),
            new Channel(7, "dvb", null, null),
            new Channel(8, "dvb", "999999999999999999999999", "Overflow"),
            new Channel(9, "dvb", "2", "Two")
        };
        Arrays.sort(channels, Channel.ORDER);
        long[] expected = {6, 5, 9, 4, 3, 2, 1, 7, 8};
        for (int i = 0; i < expected.length; i++) {
            if (channels[i].id != expected[i]) throw new AssertionError("Wrong order at " + i);
        }
    }
}
