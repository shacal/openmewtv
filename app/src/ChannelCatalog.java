package fi.rembo.openmewtv;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class ChannelCatalog {
    private ChannelCatalog() {}

    static void prepare(Context context, List<Channel> channels) {
        try (BufferedReader config = new BufferedReader(new InputStreamReader(
                context.getResources().openRawResource(R.raw.lineup), StandardCharsets.UTF_8))) {
            Lineup.apply(channels, config);
        } catch (IOException ignored) {
            // The provider list still works if no local preferences can be read.
        }
    }
}
