package fi.rembo.openmewtv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class TvSheet extends Dialog {
    private static final int FOCUS = 0x94515dc3;
    private static final int LABEL = 0xfffafaff;
    private static final int ACCENT = 0xffadb7ff;
    private static final int SECONDARY = 0xffb2b7cb;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int[][] STATES = {
        {android.R.attr.state_selected}, {android.R.attr.state_pressed}, {}
    };

    static final class Option {
        final String section;
        final String label;
        final boolean checked;

        Option(String section, String label, boolean checked) {
            this.section = section;
            this.label = label;
            this.checked = checked;
        }
    }

    private static java.lang.ref.WeakReference<TvSheet> visible = new java.lang.ref.WeakReference<>(null);

    static void closeFor(Activity owner) {
        TvSheet sheet = visible.get();
        if (sheet != null && sheet.getOwnerActivity() == owner && sheet.isShowing()) sheet.dismiss();
    }

    private final LinearLayout panel;
    private final TextView heading;
    private TextView body;
    private final ListView list;
    private final BaseAdapter rows;

    static TvSheet show(Activity owner, String title, String[] labels, int focus, IntConsumer pick) {
        return show(owner, title, Arrays.asList(labels), focus, pick);
    }

    static TvSheet show(Activity owner, String title, List<?> items, int focus, IntConsumer pick) {
        TvSheet sheet = new TvSheet(owner, title, null, items, pick);
        sheet.open(focus);
        return sheet;
    }

    static TvSheet privateMessage(Activity owner, int title, String message) {
        TvSheet sheet = new TvSheet(owner, owner.getString(title), message,
                Arrays.asList(owner.getString(android.R.string.cancel)), null);
        sheet.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        sheet.open(0);
        return sheet;
    }

    static TvSheet ask(Activity owner, int title, String message, int[] labels, IntConsumer pick) {
        List<String> items = new java.util.ArrayList<>();
        for (int label : labels) items.add(owner.getString(label));
        TvSheet sheet = new TvSheet(owner, owner.getString(title), message, items, pick);
        sheet.open(0);
        return sheet;
    }

    static void message(Activity owner, int title, int message) {
        new TvSheet(owner, owner.getString(title), owner.getString(message),
                Arrays.asList(owner.getString(android.R.string.ok)), null).open(0);
    }

    private TvSheet(Activity owner, String title, String message, List<?> items, IntConsumer pick) {
        super(owner);
        setOwnerActivity(owner);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        DisplayMetrics screen = owner.getResources().getDisplayMetrics();
        int maxHeight = screen.heightPixels - 2 * Math.max(dp(27), screen.heightPixels / 20);
        panel = new LinearLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(
                        Math.min(maxHeight, MeasureSpec.getSize(heightSpec)), MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(22), dp(16), dp(16));


        heading = text(25, LABEL, 2);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setAccessibilityHeading(true);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heading.setPadding(dp(12), 0, dp(12), dp(16));
        panel.addView(heading, MATCH_PARENT, WRAP_CONTENT);
        setTitle(title);
        if (message != null) {
            body = text(16, SECONDARY, 15);
            body.setText(message);
            body.setPadding(dp(12), 0, dp(12), dp(16));
            panel.addView(body, MATCH_PARENT, WRAP_CONTENT);
        }

        rows = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View recycled, ViewGroup parent) {
                Row row = recycled == null ? new Row() : (Row) recycled;
                Object item = getItem(position);
                Option option = item instanceof Option ? (Option) item : null;
                Object previous = position == 0 ? null : getItem(position - 1);
                boolean first = option != null && (!(previous instanceof Option)
                        || !option.section.equals(((Option) previous).section));
                row.bind(option == null ? item.toString() : option.label, option, first, position);
                return row;
            }
        };
        list = new ListView(getContext());
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(6));
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, index, id) -> {
            dismiss();
            if (pick != null) pick.accept(index);
        });
        panel.addView(list, MATCH_PARENT, WRAP_CONTENT);
        android.widget.FrameLayout edge = new android.widget.FrameLayout(getContext());
        edge.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00080b16, 0xee080b16, 0xfc080b16, 0xff080b16}));
        int inset = Math.max(dp(48), screen.widthPixels / 20);
        int width = Math.min(dp(404), screen.widthPixels - 2 * inset);
        android.widget.FrameLayout.LayoutParams placement = new android.widget.FrameLayout.LayoutParams(
                width, WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        placement.rightMargin = inset;
        edge.addView(panel, placement);
        setContentView(edge);

        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.08f);
        window.setWindowAnimations(0);
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        params.x = 0;
        params.width = Math.min(screen.widthPixels, width + inset + dp(196));
        params.height = MATCH_PARENT;
        window.setAttributes(params);
    }

    private void open(int focus) {
        show();
        visible = new java.lang.ref.WeakReference<>(this);
        list.requestFocus();
        list.setSelection(focus);
        if (ValueAnimator.areAnimatorsEnabled()) {
            panel.setTranslationX(dp(14));
            panel.setAlpha(0f);
            panel.animate().translationX(0f).alpha(1f).setDuration(140)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    void setMessage(String message) {
        body.setText(message);
    }

    @Override public void setTitle(CharSequence title) {
        super.setTitle(title);
        heading.setText(title);
    }

    static TvSheet search(Activity owner, java.util.function.Consumer<String> submit) {
        android.widget.EditText field = new android.widget.EditText(owner);
        field.setSingleLine();
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        TvSheet sheet = new TvSheet(owner, owner.getString(R.string.search_guide), null,
                Arrays.asList(owner.getString(android.R.string.search_go)), i -> submit.accept(field.getText().toString().trim()));
        sheet.panel.addView(field, 1, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        field.setOnEditorActionListener((v, action, event) -> {
            if (event == null || event.getAction() == android.view.KeyEvent.ACTION_UP) {
                sheet.dismiss();
                submit.accept(field.getText().toString().trim());
            }
            return true;
        });
        sheet.open(0);
        field.requestFocus();
        return sheet;
    }

    void resultsChanged() {
        rows.notifyDataSetChanged();
        if (rows.getCount() == 1) {
            // The initially empty list cannot take focus when the sheet opens.
            list.post(() -> {
                if (!isShowing()) return;
                list.requestFocus();
                list.setSelection(0);
            });
        }
    }

    void itemsChanged() {
        rows.notifyDataSetChanged();
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private GradientDrawable surface(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView text(int size, int color, int lines) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(new ColorStateList(STATES, new int[] {LABEL, LABEL, color}));
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private final class Row extends LinearLayout {
        private final TextView section = text(16, ACCENT, 1);
        private final TextView label = text(18, LABEL, 2);
        private final TextView detail = text(15, SECONDARY, 4);
        private final TextView check = text(21, ACCENT, 1);

        Row() {
            super(TvSheet.this.getContext());
            setOrientation(VERTICAL);
            setScreenReaderFocusable(true);
            section.setTypeface(MEDIUM);
            addView(section, MATCH_PARENT, WRAP_CONTENT);

            LinearLayout content = new LinearLayout(getContext());
            content.setGravity(Gravity.CENTER_VERTICAL);
            content.setMinimumHeight(dp(52));
            content.setPadding(dp(16), dp(9), dp(16), dp(9));
            StateListDrawable background = new StateListDrawable();
            background.addState(STATES[0], surface(FOCUS, 9));
            background.addState(STATES[1], surface(FOCUS, 9));
            background.addState(STATES[2], new ColorDrawable(Color.TRANSPARENT));
            content.setBackground(background);
            addView(content, MATCH_PARENT, WRAP_CONTENT);

            LinearLayout copy = new LinearLayout(getContext());
            copy.setOrientation(VERTICAL);
            label.setTypeface(MEDIUM);
            copy.addView(label, MATCH_PARENT, WRAP_CONTENT);
            copy.addView(detail, MATCH_PARENT, WRAP_CONTENT);
            content.addView(copy, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
            check.setText("✓");
            check.setGravity(Gravity.END);
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(check, dp(32), WRAP_CONTENT);
        }

        void bind(String value, Option option, boolean first, int position) {
            section.setVisibility(first ? VISIBLE : GONE);
            if (first) {
                section.setText(option.section);
                section.setPadding(dp(12), position == 0 ? 0 : dp(10), dp(12), dp(8));
            }
            check.setVisibility(option != null && option.checked ? VISIBLE : GONE);
            if (option != null) {
                String description = option.section + ", " + value;
                setContentDescription(option.checked
                        ? getContext().getString(R.string.track_selected, description) : description);
            } else {
                setContentDescription(null);
            }
            int split = value.indexOf('\n');
            label.setText(split < 0 ? value : value.substring(0, split));
            detail.setText(split < 0 ? null : value.substring(split + 1));
            detail.setVisibility(split < 0 ? GONE : VISIBLE);
        }
    }
}
