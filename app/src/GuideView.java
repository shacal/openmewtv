package fi.rembo.openmewtv;

import static fi.rembo.openmewtv.GuideLayout.*;

import android.content.Context;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public final class GuideView extends FrameLayout {
    static final int VIDEO_X = 48, VIDEO_Y = 30, VIDEO_WIDTH = 320, VIDEO_HEIGHT = 180;
    private static final int ROWS = 5, LEFT = 264, RIGHT = 912, WIDTH = 432;
    private static final int GRID = 250, PITCH = 46, HEIGHT = 42, INFO = 392;
    private static final long SPAN = 3 * STEP;
    private static final int FOCUS = 0xff414986, WHITE = 0xfffafaff, ACCENT = 0xffc1bdff,
            MUTED = 0xffb2b7cb, RULE = 0x20d7daff, DIVIDER = 0x48d7daff;
    private final LinearGradient background = new LinearGradient(0, 0, 0, 540,
            0xff191b29, 0xff080910, Shader.TileMode.CLAMP);
    private final Path video = new Path();
    private static final class WrappedText {
        final String text;
        final int lines;
        final StaticLayout layout;

        WrappedText(String text, int width, int lines, TextPaint paint) {
            this.text = text;
            this.lines = lines;
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), new TextPaint(paint), width)
                    .setIncludePad(false).setMaxLines(lines)
                    .setEllipsize(TextUtils.TruncateAt.END).build();
        }
    }

    private final WrappedText[] layouts = new WrappedText[48];
    private int layoutCursor;
    private long shownWindow = Long.MIN_VALUE, shownMinute = Long.MIN_VALUE;
    private final String[] ticks = new String[3];
    private String dayLabel, timeLabel;
    private int detailIndex = -1;
    private GuideLoader.Row detailRow;
    private Entry detailChoice;
    private String station, heading, range, nextTime, nextTitle;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF logoBounds = new RectF();
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG | TextPaint.FILTER_BITMAP_FLAG);
    private final List<Channel> channels;
    private final Consumer<Channel> onTune;
    private final GuideLoader.Row[] rows = new GuideLoader.Row[ROWS];
    private final SimpleDateFormat clock, day;
    private GuideLoader loader;
    private int index;
    private long start, window, focusStart, focusEnd;
    private GuideDays days;
    private long limit;
    private final WatchTimers timers;
    private final Activity owner;
    private TvSheet sheet;
    private boolean live = true;
    boolean preview;

    GuideView(Activity context, List<Channel> channels, Channel selected, Consumer<Channel> onTune, WatchTimers timers) {
        super(context);
        owner = context;
        this.timers = timers;
        this.channels = new ArrayList<>(channels);
        this.onTune = onTune;
        for (int i = 0; selected != null && i < channels.size(); i++) {
            if (channels.get(i).id == selected.id) index = i;
        }
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        clock = new SimpleDateFormat(context.getString(R.string.guide_clock), locale);
        // English and Finnish have a chosen format. Other languages use Android's own order.
        String language = locale.getLanguage();
        day = new SimpleDateFormat(language.equals("en") || language.equals("fi")
                ? context.getString(R.string.guide_day)
                : android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale);
        video.addRoundRect(VIDEO_X, VIDEO_Y, VIDEO_X + VIDEO_WIDTH, VIDEO_Y + VIDEO_HEIGHT,
                12, 12, Path.Direction.CW);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
        setWillNotDraw(false);
        setFocusableInTouchMode(true);
        setFocusable(true);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestFocus();
        loader = new GuideLoader(getContext());
        start = -1;
        tick.run();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        if (sheet != null) sheet.dismiss();
        loader.close();
        loader = null;
        super.onDetachedFromWindow();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            long base = now - now % STEP;
            if (days == null || days.edges[0] != base) {
                days = new GuideDays(now, ZoneId.systemDefault());
                if (live || focusStart <= now || days.index(focusStart) < 0) jump(index, now);
                else if (start < base) jump(index, focusStart);
                else start = days.edges[days.index(focusStart)];
            }
            invalidate();
            postDelayed(this, 60000 - now % 60000);
        }
    };

    private int first() {
        return index / ROWS * ROWS;
    }

    void timersChanged() {
        detailIndex = -1;
        invalidate();
    }

    void reload() {
        if (loader != null) loadPage();
    }

    private void loadPage() {
        Arrays.fill(rows, null);
        int end = Math.min(first() + ROWS, channels.size());
        if (end > first()) {
            loader.load(channels.subList(first(), end), start, limit, (i, row) -> {
                rows[i] = row;
                if (i == index % ROWS) reveal();
                invalidate();
            });
        }
    }

    private Entry selected(long now) {
        GuideLoader.Row row = rows[index % ROWS];
        if (row == null) return null;
        return live ? focus(row.entries, now, now + 1) : focus(row.entries, focusStart, focusEnd);
    }

    private void reveal() {
        Entry e = selected(System.currentTimeMillis());
        if (live) window = start;
        else if (e != null && (e.start >= window + SPAN || e.end <= window)) {
            window = Math.max(start, Math.min(e.start - e.start % STEP, limit - SPAN));
        }
    }

    private void jump(int channel, long time) {
        long now = System.currentTimeMillis();
        int d = days.index(Math.max(time, now));
        if (d < 0) return;
        index = channel;
        start = days.edges[d];
        limit = days.edges[d + 1];
        live = time <= now;
        focusStart = Math.max(time, now);
        focusEnd = focusStart + 1;
        window = Math.max(start, Math.min(focusStart - focusStart % STEP, limit - SPAN));
        loadPage();
        invalidate();
    }

    private void chooseDay() {
        List<String> labels = new ArrayList<>();
        labels.add(owner.getString(R.string.search_guide));
        for (int i = 0; i < 7; i++) labels.add(day.format(days.edges[i]));
        sheet = TvSheet.show(owner, owner.getString(R.string.pick_day), labels, 1 + days.index(start), i -> {
            if (i == 0) sheet = TvSheet.search(owner, this::search);
            else jump(index, days.edges[i - 1]);
        });
    }

    private void search(String term) {
        if (term.isEmpty() || loader == null) return;
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        GuideLoader results = new GuideLoader(owner);
        TvSheet panel = TvSheet.show(owner, owner.getString(R.string.guide_loading), labels, 0,
                i -> actions.get(i).run());
        sheet = panel;
        panel.setOnDismissListener(dialog -> results.close());
        results.search(channels, days, term, (channel, p) -> {
            labels.add(channel.number + "  " + channel.name + (p == null ? "" :
                    "\n" + day.format(p.start) + "  " + clock.format(p.start) + "  " + p.title));
            actions.add(() -> jump(channels.indexOf(channel), p == null ? System.currentTimeMillis() : p.start));
            panel.resultsChanged();
        }, () -> panel.setTitle(labels.isEmpty() ? owner.getString(R.string.no_results) : term));
    }

    private void horizontal(int direction) {
        long now = System.currentTimeMillis();
        Entry current = selected(now);
        if (current == null) {
            if (rows[index % ROWS] != null) jump(index, direction > 0 ? limit : start - 1);
            return;
        }
        List<Entry> entries = rows[index % ROWS].entries;
        int target = entries.indexOf(current) + direction;
        if (target < 0 || target >= entries.size()) {
            long edge = direction > 0 ? limit : start - 1;
            if (current.program != null)
                edge = direction > 0 ? current.program.end : current.program.start - 1;
            jump(index, edge);
            return;
        }
        Entry next = entries.get(target);
        live = next.contains(now);
        focusStart = next.start;
        focusEnd = next.end;
        reveal();
    }

    @Override public boolean onKeyUp(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER ||
                key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (!event.isCanceled() && !channels.isEmpty()) {
                long now = System.currentTimeMillis();
                Entry e = selected(now);
                if (e != null && e.program != null && e.program.start > now) {
                    timers.toggle(channels.get(index), e.program.start);
                    invalidate();
                } else if (live || (e != null && (e.contains(now)
                        || (e.program != null && e.program.start <= now && now < e.program.end)))) onTune.accept(channels.get(index));
            }
            return true;
        }
        return super.onKeyUp(key, event);
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        switch (key) {
            case KeyEvent.KEYCODE_MENU:
                if (event.getRepeatCount() == 0) chooseDay();
                return true;
            case KeyEvent.KEYCODE_SEARCH:
                if (event.getRepeatCount() == 0) sheet = TvSheet.search(owner, this::search);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                int page = first();
                int next = index + (key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (next >= 0 && next < channels.size()) {
                    index = next;
                    if (first() != page) loadPage();
                    reveal();
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                horizontal(key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return true;
            default:
                return super.onKeyDown(key, event);
        }
        invalidate();
        return true;
    }

    private String title(Entry entry) {
        if (entry == null || entry.program == null) return getContext().getString(R.string.guide_gap);
        return entry.program.title.isEmpty() ? getContext().getString(R.string.guide_unknown)
                : entry.program.title;
    }

    private void style(int size, int color, Typeface face) {
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setColor(color);
    }

    private String singleLine(String text) {
        return text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    private void label(Canvas canvas, String text, float x, float center, float width) {
        if (width <= 0) return;
        String line = singleLine(text);
        if (paint.measureText(line) > width) {
            line = TextUtils.ellipsize(line, paint, width, TextUtils.TruncateAt.END).toString();
        }
        canvas.drawText(line, x, center - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private StaticLayout wrap(String text, int width, int lines) {
        // Layouts retain their paint. Keep a bounded cache across logo callbacks and key repeats.
        for (WrappedText item : layouts) {
            if (item == null || item.layout.getWidth() != width || item.lines != lines) continue;
            TextPaint saved = item.layout.getPaint();
            if (saved.getTextSize() == paint.getTextSize() && saved.getTypeface() == paint.getTypeface()
                    && saved.getColor() == paint.getColor() && text.equals(item.text)) {
                return item.layout;
            }
        }
        WrappedText item = new WrappedText(text, width, lines, paint);
        layouts[layoutCursor] = item;
        layoutCursor = (layoutCursor + 1) % layouts.length;
        return item.layout;
    }

    private void drawLayout(Canvas canvas, StaticLayout layout, int x, float top) {
        canvas.save();
        canvas.translate(x, top);
        layout.draw(canvas);
        canvas.restore();
    }

    private void progress(Canvas canvas, Program program, long now, float left, float right, float y) {
        if (right <= left) return;
        // The visible entry may be clipped at either end of the guide window.
        float elapsed = (now - program.start) / (float) (program.end - program.start);
        paint.setColor(0x33d7daff);
        canvas.drawRect(left, y, right, y + 1.5f, paint);
        paint.setColor(ACCENT);
        canvas.drawRect(left, y, left + elapsed * (right - left), y + 1.5f, paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        // Logical 960 x 540 at 2x on a 1080p TV. Keep content inside the overscan inset.
        canvas.scale(getWidth() / 960f, getHeight() / 540f);
        Context c = getContext();
        long now = System.currentTimeMillis();
        canvas.save();
        if (preview) canvas.clipOutPath(video);
        paint.setShader(background);
        canvas.drawRect(0, 0, 960, 540, paint);
        paint.setShader(null);
        canvas.restore();
        if (!preview) {
            paint.setColor(0xff10111a);
            canvas.drawPath(video, paint);
            style(24, WHITE, MEDIUM);
            label(canvas, c.getString(R.string.guide_title), 72, 120, 272);
        }
        if (shownMinute != now / 60000) {
            shownMinute = now / 60000;
            timeLabel = clock.format(now);
        }
        style(20, WHITE, MEDIUM);
        float clockWidth = (float) Math.ceil(paint.measureText(timeLabel));
        label(canvas, timeLabel, RIGHT - clockWidth, 42, clockWidth);
        if (channels.isEmpty()) {
            style(18, MUTED, Typeface.DEFAULT);
            label(canvas, c.getString(R.string.empty), INFO, 120, RIGHT - INFO);
            canvas.restore();
            return;
        }
        Entry choice = selected(now);
        details(canvas, choice, now);
        if (shownWindow != window) {
            shownWindow = window;
            dayLabel = day.format(window);
            for (int i = 0; i < ticks.length; i++) ticks[i] = clock.format(window + i * STEP);
        }
        style(15, ACCENT, MEDIUM);
        label(canvas, dayLabel, 48, 231, LEFT - 68);
        style(14, MUTED, MEDIUM);
        for (int i = 0; i < ticks.length; i++) {
            label(canvas, ticks[i], LEFT + i * WIDTH / 2, 231, WIDTH / 2);
        }
        int count = Math.min(ROWS, channels.size() - first());
        paint.setColor(RULE);
        canvas.drawRect(48, GRID - 5, RIGHT, GRID - 4.5f, paint);
        for (int i = 0; i < count; i++) {
            int y = GRID + i * PITCH;
            drawRow(canvas, i, y, choice, now);
            paint.setColor(RULE);
            canvas.drawRect(48, y + HEIGHT + 2, RIGHT, y + HEIGHT + 2.5f, paint);
        }
        if (window <= now && now < window + SPAN) {
            int x = LEFT + pixels(0, now - window, WIDTH);
            paint.setColor(ACCENT);
            canvas.drawCircle(x + 0.5f, GRID - 5, 2.5f, paint);
        }
        style(14, MUTED, MEDIUM);
        label(canvas, c.getString(R.string.guide_hint), 48, 502, RIGHT - 48);
        canvas.restore();
    }

    private void updateDetails(GuideLoader.Row row, Entry choice) {
        Context c = getContext();
        detailIndex = index;
        detailRow = row;
        detailChoice = choice;
        Channel channel = channels.get(index);
        station = c.getString(R.string.station, channel.number, channel.name);
        heading = choice == null ? c.getString(row == null ? R.string.guide_loading : row.status)
                : title(choice);
        Program p = choice == null ? null : choice.program;
        if (p != null && timers.marked(channel, p.start))
            heading = owner.getString(R.string.watch_mark, heading);
        range = p == null ? "" : c.getString(R.string.guide_range, clock.format(p.start), clock.format(p.end));
        setContentDescription(station + "  " + heading + "  " + range);
        nextTime = "";
        nextTitle = title(null);
        if (choice == null) return;
        for (Entry e : row.entries) {
            if (e.start >= choice.end && e.program != null) {
                nextTime = clock.format(e.start);
                nextTitle = title(e);
                break;
            }
        }
    }

    private void details(Canvas canvas, Entry choice, long now) {
        GuideLoader.Row row = rows[index % ROWS];
        if (index != detailIndex || row != detailRow || choice != detailChoice) updateDetails(row, choice);
        Program p = choice == null ? null : choice.program;
        style(16, ACCENT, MEDIUM);
        label(canvas, station, INFO, 42, p == null ? 420 : 278);
        if (p != null) {
            style(16, MUTED, MEDIUM);
            label(canvas, range, 686, 42, 138);
        }
        style(25, WHITE, Typeface.DEFAULT_BOLD);
        StaticLayout headline = wrap(singleLine(heading), RIGHT - INFO, 2);
        drawLayout(canvas, headline, INFO, 60);
        if (choice == null) return;
        if (p != null && !p.description.isEmpty()) {
            style(16, MUTED, Typeface.DEFAULT);
            StaticLayout summary = wrap(singleLine(p.description), RIGHT - INFO, 3 - headline.getLineCount());
            drawLayout(canvas, summary, INFO, 65 + headline.getHeight());
        }
        if (p != null && choice.contains(now)) progress(canvas, p, now, INFO, RIGHT, 169);
        style(15, ACCENT, MEDIUM);
        String prefix = getContext().getString(R.string.guide_next);
        int x = INFO + (int) Math.ceil(paint.measureText(prefix)) + 12;
        label(canvas, prefix, INFO, 195, x - INFO);
        if (!nextTime.isEmpty()) {
            style(15, MUTED, MEDIUM);
            label(canvas, nextTime, x, 195, 50);
            x += 56;
        }
        style(16, WHITE, Typeface.DEFAULT);
        label(canvas, nextTitle, x, 195, RIGHT - x);
    }

    private void drawRow(Canvas canvas, int i, int y, Entry choice, long now) {
        Channel channel = channels.get(first() + i);
        GuideLoader.Row row = rows[i];
        boolean active = first() + i == index;
        if (active) {
            paint.setColor(ACCENT);
            canvas.drawRoundRect(40, y + 9, 43, y + HEIGHT - 9, 1.5f, 1.5f, paint);
        }
        style(15, active ? WHITE : MUTED, MEDIUM);
        label(canvas, channel.number, 48, y + HEIGHT / 2, 42);
        int nameX = 149;
        if (row != null && row.logo != null) {
            paint.setColor(WHITE);
            ChannelLogos.light(canvas, row.logo, 117, y + HEIGHT / 2f, 31, 22);
            Bitmap logo = row.logo;
            float scale = Math.min(40f / logo.getWidth(), 28f / logo.getHeight());
            float w = logo.getWidth() * scale, h = logo.getHeight() * scale;
            logoBounds.set(117 - w/2, y + HEIGHT / 2 - h/2, 117 + w/2, y + HEIGHT / 2 + h/2);
            canvas.drawBitmap(logo, null, logoBounds, paint);
        }
        style(14, WHITE, active ? Typeface.DEFAULT_BOLD : MEDIUM);
        cellText(canvas, channel.name.isEmpty() ? getContext().getString(R.string.unnamed) : channel.name,
                nameX, y, LEFT - nameX - 10);
        if (row == null || row.entries.isEmpty()) {
            style(16, MUTED, Typeface.DEFAULT);
            label(canvas, getContext().getString(row == null ? R.string.guide_loading : row.status),
                    LEFT + 9, y + HEIGHT / 2, RIGHT - LEFT - 18);
            return;
        }
        for (Entry e : row.entries) {
            if (e.end <= window || e.start >= window + SPAN) continue;
            int x = LEFT + pixels(0, Math.max(0, e.start - window), WIDTH);
            int right = LEFT + pixels(0, Math.min(SPAN, e.end - window), WIDTH);
            if (right <= x) continue;
            boolean highlight = e == choice && e.program != null;
            boolean current = e.program != null && e.contains(now);
            if (highlight) {
                paint.setColor(FOCUS);
                canvas.drawRoundRect(x, y, right, y + HEIGHT, 6, 6, paint);
            } else if (x > LEFT) {
                paint.setColor(DIVIDER);
                canvas.drawRect(x, y + 10, x + 0.75f, y + HEIGHT - 10, paint);
            }
            int inset = right - x < 90 ? 5 : 9;
            if (e == choice && e.program == null) {
                // Gaps remain navigable without looking like a selected programme.
                paint.setColor(MUTED);
                canvas.drawRect(x, y + HEIGHT - 2, right, y + HEIGHT - 1, paint);
            }
            if (current) {
                int pad = Math.min(inset, (right - x) / 4);
                progress(canvas, e.program, now, x + pad, right - pad, y + HEIGHT - 2);
            }
            style(16, e.program == null ? MUTED : WHITE,
                    highlight ? Typeface.DEFAULT_BOLD : current ? MEDIUM : Typeface.DEFAULT);
            boolean marked = e.program != null && timers.marked(channel, e.program.start);
            if (marked) {
                paint.setColor(WHITE);
                float cx = x + inset + 7, cy = y + HEIGHT / 2f;
                canvas.save();
                canvas.clipRect(x, y, right, y + HEIGHT);
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setStrokeWidth(1.5f);
                canvas.drawCircle(cx, cy, 6, paint);
                canvas.drawLine(cx, cy, cx, cy - 4, paint);
                canvas.drawLine(cx, cy, cx + 3, cy + 2, paint);
                paint.setStyle(android.graphics.Paint.Style.FILL);
                canvas.restore();
                x += 19;
            }
            cellText(canvas, title(e), x + inset, y, right - x - 2 * inset);
        }
    }

    private void cellText(Canvas canvas, String text, int x, int y, int width) {
        if (width < 14) return;
        String line = singleLine(text);
        if (paint.measureText(line) <= width) {
            canvas.drawText(line, x, y + HEIGHT / 2 - (paint.ascent() + paint.descent()) / 2, paint);
            return;
        }
        // Only overflowing titles need line breaking. Two compact lines fit a 42-unit row.
        paint.setTextSize(14);
        if (width < 40) {
            label(canvas, line, x, y + HEIGHT / 2, width);
            return;
        }
        StaticLayout layout = wrap(line, width, 2);
        drawLayout(canvas, layout, x, y + HEIGHT / 2 - layout.getHeight() / 2f);
    }
}
