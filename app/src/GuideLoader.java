package fi.rembo.openmewtv;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.content.Context;
import android.media.tv.TvContract;
import android.media.tv.TvContract.Programs;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

final class GuideLoader {
    private static final String[] COLUMNS = {
        Programs.COLUMN_START_TIME_UTC_MILLIS, Programs.COLUMN_END_TIME_UTC_MILLIS,
        Programs.COLUMN_TITLE, Programs.COLUMN_SHORT_DESCRIPTION,
        Programs.COLUMN_LONG_DESCRIPTION
    };
    static final class Row {
        final List<GuideLayout.Entry> entries;
        final int status;
        Bitmap logo;

        Row(List<GuideLayout.Entry> entries, int status) {
            this.entries = entries;
            this.status = status;
        }
    }

    private final ContentResolver resolver;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private CancellationSignal active;

    private final Context context;

    GuideLoader(Context context) {
        this.context = context.getApplicationContext();
        this.resolver = context.getContentResolver();
    }

    void load(List<Channel> channels, long start, long end, BiConsumer<Integer, Row> receive) {
        cancel();
        CancellationSignal signal = new CancellationSignal();
        active = signal;
        Row[] rows = new Row[channels.size()];
        boolean[] delivered = new boolean[rows.length];
        Runnable timeout = () -> {
            if (active != signal) return;
            cancel();
            for (int i = 0; i < rows.length; i++) {
                if (!delivered[i]) receive.accept(i, failed(R.string.guide_error));
            }
        };
        main.postDelayed(timeout, 8000);
        worker.execute(() -> {
            for (int i = 0; i < rows.length && !signal.isCanceled(); i++) {
                int index = i;
                Row row = query(channels.get(i), start, end, signal);
                rows[i] = row;
                main.post(() -> {
                    if (active != signal) return;
                    delivered[index] = true;
                    receive.accept(index, row);
                });
            }
            // Optional artwork must never delay programme delivery.
            for (int i = 0; i < rows.length && !signal.isCanceled(); i++) {
                int index = i;
                try {
                    Bitmap logo = ChannelLogos.load(context, channels.get(i));
                    if (logo == null) continue;
                    main.post(() -> {
                        if (active != signal) return;
                        rows[index].logo = logo;
                        receive.accept(index, rows[index]);
                    });
                } catch (IOException | RuntimeException ignored) {
                    // Channels without accessible logos still have their number and name.
                }
            }
            main.removeCallbacks(timeout);
        });
    }

    void search(List<Channel> channels, GuideDays days, String term,
                BiConsumer<Channel, GuideLayout.Program> hit, Runnable finished) {
        cancel();
        CancellationSignal signal = active = new CancellationSignal();
        String needle = term.toLowerCase(java.util.Locale.ROOT);
        worker.execute(() -> {
            int count = 0;
            for (Channel channel : channels) {
                if (signal.isCanceled()) return;
                if ((channel.number + " " + channel.name).toLowerCase(java.util.Locale.ROOT).contains(needle))
                    main.post(() -> { if (active == signal) hit.accept(channel, null); });
            }
            outer: for (int day = 0; day < 7; day++) {
                for (Channel channel : channels) {
                    if (signal.isCanceled()) return;
                    Row row = query(channel, days.edges[day], days.edges[day + 1], signal);
                    for (GuideLayout.Entry e : row.entries) {
                        GuideLayout.Program p = e.program;
                        if (p == null || p.end <= System.currentTimeMillis()
                                || (day > 0 && p.start < days.edges[day])) continue;
                        if (p.title.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                            main.post(() -> { if (active == signal) hit.accept(channel, p); });
                            if (++count == 100) break outer;
                        }
                    }
                }
            }
            main.post(() -> { if (active == signal) finished.run(); });
        });
    }

    private Row query(Channel channel, long start, long end, CancellationSignal signal) {
        long id = channel.id;
        boolean fi = FinnishGuide.enabled(context) && FinnishGuide.supported(channel);
        List<GuideLayout.Program> xml = fi ? FinnishGuide.listings(channel, start, end)
                : Collections.emptyList();
        List<GuideLayout.Program> extra = ExtraGuide.listings(channel, start, end);
        if (!extra.isEmpty()) xml = HybridGuide.merge(xml, extra);
        int status = fi ? R.string.fi_missing : R.string.guide_gap;
        List<GuideLayout.Program> programs = new ArrayList<>();
        try (Cursor c = resolver.query(TvContract.buildProgramsUriForChannel(id, start, end),
                COLUMNS, null, null, null, signal)) {
            if (c == null && xml.isEmpty()) return failed(R.string.guide_error);
            while (c != null && !signal.isCanceled() && programs.size() < 512 && c.moveToNext()) {
                if (c.isNull(0) || c.isNull(1)) continue;
                String description = c.getString(4);
                if (description == null || description.trim().isEmpty()) description = c.getString(3);
                programs.add(new GuideLayout.Program(c.getLong(0), c.getLong(1), c.getString(2),
                        description, null));
            }
        } catch (SecurityException denied) {
            if (xml.isEmpty()) return failed(R.string.guide_denied);
            programs.clear();
        } catch (RuntimeException unavailable) {
            if (xml.isEmpty()) return failed(R.string.guide_error);
            programs.clear();
        }
        if (programs.isEmpty() && xml.isEmpty() && fi) return failed(status);
        return new Row(GuideLayout.entries(HybridGuide.merge(programs, xml), start, end), status);
    }

    private static Row failed(int status) {
        return new Row(Collections.emptyList(), status);
    }

    void cancel() {
        main.removeCallbacksAndMessages(null);
        CancellationSignal old = active;
        active = null;
        if (old != null) old.cancel();
    }

    void close() {
        cancel();
        worker.shutdownNow();
    }
}
