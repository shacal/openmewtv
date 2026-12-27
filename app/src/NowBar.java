package fi.rembo.openmewtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;

public final class NowBar extends View {
    private static final int WHITE = 0xfffafaff, MUTED = 0xffc7cce0, ACCENT = 0xffbcb2ff;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final LinearGradient shade = new LinearGradient(0, 0, 0, 125,
            new int[] {0x00060c20, 0xb3060c20, 0xee060c20, 0xfa060c20},
            new float[] {0, .28f, .65f, 1}, Shader.TileMode.CLAMP);
    private final String nextLabel;
    private String number = "", name = "", title = "", range = "", nextTitle = "", nextInfo = "";
    private Bitmap logo;
    private long start, end;
    private String[] controls = new String[0];
    private int selected;
    private float expansion;
    private long shownMinute = -1;
    private String clock = "";

    public NowBar(Context context) {
        super(context);
        nextLabel = context.getString(R.string.bar_next);
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ').trim();
    }

    public void bind(String number, String name, Bitmap logo, String title, long start, long end,
            String nextTitle, long nextStart) {
        this.number = clean(number);
        this.name = clean(name);
        this.logo = logo;
        this.title = clean(title);
        this.start = start;
        this.end = end;
        this.nextTitle = clean(nextTitle);
        java.text.DateFormat time = DateFormat.getTimeFormat(getContext());
        range = start > 0 && end > start ? time.format(start) + " – " + time.format(end) : "";
        nextInfo = nextStart > 0 ? nextLabel + "  " + time.format(nextStart) : nextLabel;
        shownMinute = -1;
        invalidate();
    }

    public void setControls(String[] labels, int selected) {
        controls = labels == null ? new String[0] : labels.clone();
        for (int i = 0; i < controls.length; i++) controls[i] = clean(controls[i]);
        this.selected = selected;
        invalidate();
    }

    public void setExpansion(float fraction) {
        expansion = fraction > 0 ? Math.min(1f, fraction) : 0f;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = System.currentTimeMillis();
        if (shownMinute != now / 60000) {
            shownMinute = now / 60000;
            clock = DateFormat.getTimeFormat(getContext()).format(now);
            postInvalidateDelayed(60000 - now % 60000);
        }

        canvas.save();
        canvas.scale(getWidth() / 960f, getHeight() / 540f);
        canvas.translate(0, 415 - 60 * expansion);
        paint.setColor(WHITE);
        paint.setShader(shade);
        canvas.drawRect(0, 0, 960, 125 + 60 * expansion, paint);
        paint.setShader(null);

        boolean hasLogo = logo != null && !logo.isRecycled();
        float left = number.isEmpty() && name.isEmpty() && !hasLogo ? 48 : 244;
        float right = nextTitle.isEmpty() ? 778 : 664;
        drawStation(canvas, hasLogo);
        if (!title.isEmpty()) {
            line(canvas, title, left, range.isEmpty() ? 74 : 81, right - left, 26, WHITE);
            if (!range.isEmpty()) {
                line(canvas, range, left, 49, right - left, 15, MUTED);
                float progress = Math.max(0, Math.min(1, (now - start) / (float) (end - start)));
                paint.setColor(0x50ffffff);
                canvas.drawRect(left, 95, right, 98, paint);
                paint.setColor(ACCENT);
                canvas.drawRect(left, 95, left + (right - left) * progress, 98, paint);
            }
        }

        paint.setTextAlign(Paint.Align.RIGHT);
        line(canvas, clock, 912, nextTitle.isEmpty() ? 72 : 47, 114, 21, WHITE);
        if (!nextTitle.isEmpty()) {
            line(canvas, nextInfo, 912, 69, 220, 14, ACCENT);
            line(canvas, nextTitle, 912, 91, 220, 17, WHITE);
        }
        paint.setTextAlign(Paint.Align.LEFT);
        if (expansion > 0) drawControls(canvas);
        canvas.restore();
    }

    private void drawStation(Canvas canvas, boolean hasLogo) {
        float x = 48;
        if (!number.isEmpty()) {
            x += line(canvas, number, x, 76, 80, 31, WHITE) + 14;
        }
        if (hasLogo) {
            float scale = Math.min((220 - x) / logo.getWidth(), 50f / logo.getHeight());
            float halfHeight = logo.getHeight() * scale / 2;
            bounds.set(x, 65 - halfHeight, x + logo.getWidth() * scale, 65 + halfHeight);
            paint.setColor(WHITE);
            ChannelLogos.light(canvas, logo, bounds.centerX(), bounds.centerY(),
                    bounds.width() * .70f, Math.max(28f, halfHeight * 1.6f));
            canvas.drawBitmap(logo, null, bounds, paint);
        } else if (!name.isEmpty()) {
            line(canvas, name, x, 72, 220 - x, 19, WHITE);
        }
    }

    private void drawControls(Canvas canvas) {
        int count = 0;
        for (String label : controls) if (!label.isEmpty()) count++;
        if (count == 0) return;
        float slot = 864f / count;
        float x = 48 + slot / 2;
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < controls.length; i++) {
            if (controls[i].isEmpty()) continue;
            int color = i == selected ? WHITE : MUTED;
            float width = line(canvas, controls[i], x, 145, slot * .9f, 17,
                    (color & 0x00ffffff) | (Math.round(255 * expansion) << 24));
            if (i == selected) {
                paint.setColor(ACCENT);
                paint.setAlpha(Math.round(255 * expansion));
                canvas.drawRect(x - width / 2, 154, x + width / 2, 157, paint);
            }
            x += slot;
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private float line(Canvas canvas, String text, float x, float y, float width, float size, int color) {
        paint.setTypeface(MEDIUM);
        paint.setTextSize(size);
        paint.setColor(color);
        String fitted = TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString();
        canvas.drawText(fitted, x, y, paint);
        return paint.measureText(fitted);
    }
}
