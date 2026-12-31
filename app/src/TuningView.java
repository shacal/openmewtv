package fi.rembo.openmewtv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.Executor;

final class TuningView extends FrameLayout {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Executor worker;
    private static final int SLOW_SECONDS = 5;
    private final Runnable reveal = this::reveal;
    private final Runnable count = this::count;
    private final TextView slow;
    private int seconds;
    private final ImageView logo;
    private final TextView station;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator sweep = ValueAnimator.ofFloat(0f, 1f);
    private final float density;
    private Channel channel;
    private volatile int generation;
    private float position;

    TuningView(Context context, Executor worker) {
        super(context);
        this.worker = worker;
        density = getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        setContentDescription(context.getString(R.string.tuning));
        setWillNotDraw(false);

        station = new TextView(context);
        station.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        station.setGravity(Gravity.CENTER);
        station.setTextColor(0xfffafaff);
        station.setTextSize(20);
        station.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        station.setSingleLine();
        station.setEllipsize(TextUtils.TruncateAt.END);
        addView(station, new LayoutParams(dp(208), dp(84), Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        logo = ChannelLogos.imageView(context);
        logo.setPadding(dp(18), dp(9), dp(18), dp(9));
        LayoutParams tile = new LayoutParams(dp(136), dp(68), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tile.topMargin = dp(8);
        addView(logo, tile);

        slow = new TextView(context);
        slow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        slow.setGravity(Gravity.CENTER);
        slow.setTextColor(0xffb2b7cb);
        slow.setTextSize(15);
        slow.setSingleLine();
        LayoutParams below = new LayoutParams(LayoutParams.MATCH_PARENT, dp(32), Gravity.TOP);
        below.topMargin = dp(96);
        addView(slow, below);

        sweep.setDuration(1250);
        sweep.setRepeatMode(ValueAnimator.REVERSE);
        sweep.setRepeatCount(ValueAnimator.INFINITE);
        sweep.addUpdateListener(animation -> {
            position = animation.getAnimatedFraction();
            invalidate();
        });
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    void showChannel(Channel next) {
        if (next == channel) return;
        channel = next;
        generation++;
        main.removeCallbacks(reveal);
        main.removeCallbacks(count);
        slow.setText(null);
        seconds = SLOW_SECONDS;
        sweep.cancel();
        setVisibility(GONE);
        logo.setImageBitmap(null);
        if (next == null) return;
        main.postDelayed(reveal, 220);
        main.postDelayed(count, SLOW_SECONDS * 1000);
        loadLogo(next, generation);
    }

    // A quick channel change never shows the text. A slow one shows that time passes.
    private void count() {
        slow.setText(getContext().getString(R.string.tuning_slow, seconds++));
        main.postDelayed(count, 1000);
    }

    private void reveal() {
        Channel target = channel;
        Context context = getContext();
        station.setText(context.getString(R.string.station, target.number,
                target.name.isEmpty() ? context.getString(R.string.unnamed) : target.name).trim());
        boolean loaded = logo.getDrawable() != null;
        station.setVisibility(loaded ? GONE : VISIBLE);
        logo.setVisibility(loaded ? VISIBLE : GONE);
        position = 0.5f;
        setVisibility(VISIBLE);
        if (ValueAnimator.areAnimatorsEnabled()) sweep.start();
    }

    private void loadLogo(Channel target, int request) {
        Context context = getContext().getApplicationContext();
        worker.execute(() -> {
            if (generation != request) return;
            try {
                Bitmap image = ChannelLogos.load(context, target);
                if (image == null) return;
                main.post(() -> {
                    if (generation != request) return;
                    logo.setImageBitmap(image);
                    station.setVisibility(GONE);
                    logo.setVisibility(VISIBLE);
                });
            } catch (IOException | RuntimeException missing) {
                // Keep the station label when the provider has no usable logo.
            }
        });
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = dp(32), right = getWidth() - left, top = dp(83);
        float radius = density * 1.5f;
        paint.setColor(0xff393e69);
        canvas.drawRoundRect(left, top, right, top + 2 * radius, radius, radius, paint);
        float length = (right - left) * 0.32f;
        float start = left + (right - left - length) * position;
        paint.setColor(0xffadb7ff);
        canvas.drawRoundRect(start, top, start + length, top + 2 * radius, radius, radius, paint);
    }

    @Override protected void onDetachedFromWindow() {
        showChannel(null);
        super.onDetachedFromWindow();
    }
}
