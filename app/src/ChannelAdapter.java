package fi.rembo.openmewtv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;

final class ChannelAdapter extends ArrayAdapter<String> {
    private static final int WHITE = 0xfffafaff, MUTED = 0xffb2b7cb;
    private static final int[][] STATES = {{android.R.attr.state_selected},
            {android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}};
    private final List<Channel> channels;
    private final Executor worker;
    private final float scale;
    private final java.text.DateFormat clock;

    ChannelAdapter(Context context, List<Channel> channels, List<String> sources, Executor worker) {
        super(context, android.R.layout.simple_list_item_1, sources);
        this.channels = channels;
        this.worker = worker;
        clock = android.text.format.DateFormat.getTimeFormat(context);
        scale = context.getResources().getDisplayMetrics().density;
    }

    private int dp(int value) { return Math.round(scale * value); }

    static GradientDrawable tile(float density, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(9 * density);
        return shape;
    }

    static StateListDrawable background(float density) {
        StateListDrawable surface = new StateListDrawable();
        for (int[] state : STATES) {
            surface.addState(state, tile(density, state.length == 0 ? 0x00000000 : 0xba4854aa));
        }
        return surface;
    }

    static ColorStateList colors(int normal) {
        return new ColorStateList(STATES, new int[]{WHITE, WHITE, WHITE, normal});
    }

    static ColorStateList controlColors() {
        return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0xff9095a9, WHITE});
    }

    private final class Row extends LinearLayout {
        final TextView number, station, programme, source;
        final ImageView logo;
        Channel bound;

        Row(Context context, int listHeight) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            // Use whole rows between the header and the controls on TV screens.
            int available = listHeight;
            int count = Math.max(1, (available + dp(5)) / dp(56));
            int height = (available + dp(5)) / count - dp(5);
            setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, Math.max(dp(48), height)));
            setPadding(dp(8), 0, dp(18), 0);
            setBackground(background(scale));
            number = column(51, 16, MUTED);
            number.setGravity(Gravity.CENTER);
            logo = ChannelLogos.imageView(context);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setPadding(dp(9), dp(5), dp(9), dp(5));
            addView(logo, new LayoutParams(dp(62), dp(36)));
            station = column(182, 18, WHITE);
            station.setPadding(dp(18), 0, dp(8), 0);
            programme = column(0, 17, 0xffd5d8e6);
            source = column(112, 15, MUTED);
            source.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        }

        TextView column(int width, int size, int color) {
            TextView label = new TextView(getContext());
            label.setDuplicateParentStateEnabled(true);
            label.setTextColor(colors(color));
            label.setTextSize(size);
            if (size >= 18) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            addView(label, new LayoutParams(dp(width), -2, width == 0 ? 1 : 0));
            return label;
        }
    }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        Row row = recycled == null ? new Row(getContext(), parent.getHeight() > dp(54) ? parent.getHeight() : dp(382)) : (Row) recycled;
        Channel channel = channels.get(position);
        long now = System.currentTimeMillis();
        String title = "";
        String detail = "";
        if (FinnishGuide.enabled(getContext()) && FinnishGuide.supported(channel)) {
            List<GuideLayout.Program> programs = FinnishGuide.listings(channel, now, now + 1);
            if (!programs.isEmpty()) {
                GuideLayout.Program p = programs.get(0);
                title = p.title;
                detail = getContext().getString(R.string.guide_range,
                        clock.format(new java.util.Date(p.start)), clock.format(new java.util.Date(p.end)));
            }
        }
        LinearLayout.LayoutParams stationParams = (LinearLayout.LayoutParams) row.station.getLayoutParams();
        float weight = title.isEmpty() ? 1f : 0f;
        if (stationParams.weight != weight) {
            stationParams.weight = weight;
            row.station.setLayoutParams(stationParams);
        }
        row.programme.setVisibility(title.isEmpty() ? View.GONE : View.VISIBLE);
        row.programme.setText(title);
        row.source.setText(detail);
        row.source.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        if (row.bound == channel) return row;
        row.bound = channel;
        String label = channel.name.isEmpty() ? getContext().getString(R.string.unnamed) : channel.name;
        row.number.setText(channel.number);
        row.station.setText(ChannelEditor.favorite(getContext(), channel)
                ? getContext().getString(R.string.starred, label) : label);
        row.logo.setImageBitmap(null);
        worker.execute(() -> {
            try {
                Bitmap logo = ChannelLogos.load(getContext(), channel);
                if (logo == null) return;
                row.post(() -> {
                    if (row.bound != channel) return;
                    row.logo.setImageBitmap(logo);
                });
            } catch (IOException | RuntimeException missing) {
                // A missing image leaves the station name and number intact.
            }
        });
        return row;
    }
}
