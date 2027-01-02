/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Modified for OpenMewTV from AOSP Live TV 4e256ebdeb1333af4f2b9832d61078965e4a672f.
// src/com/android/tv/MainActivity.java: remote key routing for local overlays.
// src/com/android/tv/ChannelTuner.java: wrap in an already filtered channel list.
// src/com/android/tv/ui/KeypadChannelSwitchView.java: timed numeric selection without suggestions.
package fi.rembo.openmewtv;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.util.Log;
import android.view.KeyEvent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvContract.Channels;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.media.tv.TvView;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.TextClock;
import android.graphics.Typeface;
import android.animation.ValueAnimator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements RemoteService.Listener {
    private static final String TAG = "OpenMewTV";
    private static final String CHANNELS = "fi.rembo.openmewtv.CHANNELS";
    static final String OPEN_GUIDE = "fi.rembo.openmewtv.OPEN_GUIDE";
    static final String LIVE_TV = "fi.rembo.openmewtv.LIVE_TV";
    private int pendingRemote;
    private boolean requestList;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!started) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                Log.i(TAG, "screen off");
                closeRestart();
                pendingRemote = 0;
                dismissGuide();
                clearBanner();
                closeImport();
                timers.stop();
                playback.pause();
            } else {
                Log.i(TAG, "screen on");
                resumePlayback();
            }
        }
    };
    private static final String READ = "android.permission.READ_TV_LISTINGS";
    private static final int REQUEST = 1;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int READ_ATTEMPTS = 2;
    private int generation;
    private Runnable readTimeout;
    private boolean denied;
    private FrameLayout root;
    private LinearLayout menu;
    private TextView status;
    private Button action;
    private ListView list;
    private PlaybackSession playback;
    private List<Channel> channels;
    private List<Channel> catalog;
    private final java.util.Set<Long> dvb = new java.util.HashSet<>();
    private final Map<Long,String> stationLabels = new HashMap<>();
    private Button editButton, trackButton;
    private Channel selected;
    private GuideView guide;
    private WatchTimers timers;
    private TvView player;
    private NowBar banner;
    private GuideLoader bannerLoader;
    private Channel bannerChannel;
    private Bitmap bannerLogo;
    private final List<Runnable> controlActions = new ArrayList<>();
    private String[] controlLabels;
    private int controlIndex;
    private boolean controlsOpen;
    private float expansion;
    private ValueAnimator expansionAnimator;
    // Refresh on programme boundaries while the list is visible, never during playback.
    private final Runnable listMinute = new Runnable() {
        @Override public void run() {
            if (!started || !menu.isShown()) return;
            list.invalidateViews();
            list.postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };

    private static final int RESTART_NOTICE_SECONDS = 10;
    // The input may still be starting soon after boot.
    private static final int BOOT_MS = 120000;
    private RestartHistory restarts;
    private TvSheet restartNotice;
    private int restartSeconds;
    private final Runnable restartTick = this::restartTick;

    private boolean started;
    private final TrackMenu tracks = new TrackMenu();
    private boolean centerHeld;
    private final Runnable held = () -> centerHeld = true;
    private String digits = "";
    private final Runnable commitNumber = this::selectNumber;
    private final Runnable hideBanner = this::fadeBanner;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Log.i(TAG, "create");
        if (state == null) readLaunch(getIntent());
        root = new FrameLayout(this);
        timers = new WatchTimers(this, () -> catalog, this::play, () -> {
            if (guide != null) guide.timersChanged();
        });
        player = new TvView(this);
        player.setFocusable(false);
        root.addView(player);
        TextView notice = new TextView(this);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(dp(48), dp(27), dp(48), dp(27));
        root.addView(notice);
        TuningView tuning = new TuningView(this, worker);
        // The slow text sits below the bar without moving the logo and the bar.
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(dp(240), dp(136), Gravity.CENTER);
        place.topMargin = dp(32);
        root.addView(tuning, place);
        playback = new PlaybackSession(player, notice, tuning, tracks);
        restarts = new RestartHistory(getSharedPreferences("restart", MODE_PRIVATE));
        playback.setInputListener(new PlaybackSession.InputListener() {
            @Override public void onInputStuck() { offerRestart(); }
            @Override public void onInputAnswered() { closeRestart(); }
            @Override public void onVideo() { restarts.played(); }
        });
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) root.post(this::picture);
        });
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        menu.setPadding(dp(48), dp(27), screenWidth / 3, dp(27));
        root.addView(menu);
        menu.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff080b16, 0xff080b16, 0xfc080b16, 0xf6080b16, 0xe4080b16, 0x30080b16, 0x00080b16}));
        TextView title = new TextView(this);
        title.setText(R.string.title);
        title.setTextSize(19);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(0xffffffff);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(title, new LinearLayout.LayoutParams(dp(108), dp(34)));
        heading.setPadding(0, 0, 0, dp(16));
        TextView shortcut = new TextView(this);
        shortcut.setText(R.string.guide_shortcut);
        shortcut.setGravity(Gravity.CENTER);
        shortcut.setTextSize(15);
        shortcut.setTextColor(0xffb2b7cb);
        heading.addView(shortcut, new LinearLayout.LayoutParams(0, -2, 1));
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour(getString(R.string.guide_clock));
        clock.setFormat12Hour("h:mm a");
        clock.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        clock.setTextSize(21);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setTextColor(0xfffafaff);
        heading.addView(clock, new LinearLayout.LayoutParams(dp(108), -2));
        menu.addView(heading);
        status = new TextView(this);
        status.setTextSize(18);
        menu.addView(status);
        action = new Button(this);
        menu.addView(action);
        list = new ListView(this);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setDivider(new android.graphics.drawable.ColorDrawable(0));
        list.setDividerHeight(dp(5));
        list.setVerticalScrollBarEnabled(false);
        list.setItemsCanFocus(false);
        menu.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout tools = new LinearLayout(this);
        editButton = toolButton(tools, R.string.edit_channels, v -> editChannels());
        trackButton = toolButton(tools, R.string.tracks, v -> openTracks(false));
        tools.setPadding(0, dp(10), 0, 0);
        menu.addView(tools);
        banner = new NowBar(this);
        banner.setAlpha(0f);
        banner.setVisibility(View.GONE);
        root.addView(banner, new FrameLayout.LayoutParams(-1, -1));
        // A cold guide launch needs the window dimensions for the live preview.
        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (pendingRemote == KeyEvent.KEYCODE_GUIDE && channels != null && r > l && b > t) {
                routeLaunch();
            }
        });
        setContentView(root);
    }

    private Button toolButton(LinearLayout tools, int label, View.OnClickListener handler) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setEnabled(false);
        button.setOnClickListener(handler);
        button.setStateListAnimator(null);
        button.setBackground(ChannelAdapter.background(getResources().getDisplayMetrics().density));
        button.setTextColor(ChannelAdapter.controlColors());
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(6), 0, dp(6), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
        if (tools.getChildCount() != 0) params.leftMargin = dp(6);
        tools.addView(button, params);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onStart() {
        super.onStart();
        Log.i(TAG, "start");
        started = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, filter);
        refresh();
    }

    private void message(int text, int button, View.OnClickListener click) {
        list.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        status.setText(text);
        action.setVisibility(click == null ? View.GONE : View.VISIBLE);
        if (click != null) {
            action.setText(button);
            action.setOnClickListener(click);
            action.requestFocus();
        }
    }

    private void refresh() {
        int current = ++generation;
        cancelReadTimeout();
        if (checkSelfPermission(READ) != PackageManager.PERMISSION_GRANTED) {
            message(denied ? R.string.denied : R.string.permission, R.string.request,
                    v -> requestPermissions(new String[]{READ}, REQUEST));
            return;
        }
        message(R.string.loading, 0, null);
        startRead(current, 1);
    }

    private void cancelReadTimeout() {
        if (readTimeout != null) root.removeCallbacks(readTimeout);
        readTimeout = null;
    }

    // A provider call can block without failing, for example after standby. It cannot
    // be cancelled, so each attempt has its own thread and the first result wins.
    private void startRead(int current, int attempt) {
        long since = SystemClock.elapsedRealtime();
        Log.i(TAG, "channel read " + attempt);
        readTimeout = () -> {
            if (current != generation) return;
            Log.w(TAG, "channel read " + attempt + " timed out");
            if (attempt < READ_ATTEMPTS) startRead(current, attempt + 1);
            else showRetry(R.string.unavailable);
        };
        root.postDelayed(readTimeout, READ_TIMEOUT_MS);
        new Thread(() -> {
            List<Channel> channels = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            java.util.Set<Long> broadcast = new java.util.HashSet<>();
            try {
                readChannels(channels, labels, broadcast);
            } catch (RuntimeException unavailable) {
                // Some TVs restrict provider access even with the listings permission.
                runOnUiThread(() -> {
                    if (current != generation) return;
                    Log.w(TAG, "channel read " + attempt + " failed");
                    cancelReadTimeout();
                    showRetry(R.string.unavailable);
                });
                return;
            }
            runOnUiThread(() -> {
                if (current != generation) return;
                // Discard any other attempt that finishes later.
                generation++;
                cancelReadTimeout();
                Log.i(TAG, "channel read " + attempt + " done ms=" + (SystemClock.elapsedRealtime() - since));
                if (channels.isEmpty()) {
                    message(R.string.empty, R.string.bar_settings, v ->
                            TvSheet.show(this, getString(R.string.bar_settings),
                                    new String[]{getString(R.string.iptv), getString(R.string.retry)}, 0,
                                    i -> { if (i == 0) iptv(); else refresh(); }));
                    return;
                }
                dvb.clear();
                dvb.addAll(broadcast);
                catalog = channels;
                if (selected != null) {
                    for (Channel c : channels) {
                        if (c.id == selected.id && c.input.equals(selected.input)) {
                            selected = c;
                            break;
                        }
                    }
                }
                stationLabels.clear();
                for (int i = 0; i < channels.size(); i++) stationLabels.put(channels.get(i).id, labels.get(i));
                applyChannelFilter(null);
                editButton.setEnabled(true);
                updateListings();
                status.setVisibility(View.GONE);
                list.setOnItemClickListener((parent, view, position, id) -> play(this.channels.get(position)));
                list.setVisibility(View.VISIBLE);
                routeLaunch();
            });
        }, "channel-read").start();
    }

    private boolean isHome(Intent intent) {
        return intent.hasCategory(Intent.CATEGORY_HOME) || (intent.getComponent() != null
                && (getPackageName() + ".Home").equals(intent.getComponent().getClassName()));
    }

    private void readLaunch(Intent intent) {
        String action = intent.getAction();
        requestList = !isHome(intent) && CHANNELS.equals(action);
        pendingRemote = 0;
        if (isHome(intent) || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        if (OPEN_GUIDE.equals(action)) pendingRemote = KeyEvent.KEYCODE_GUIDE;
        if (LIVE_TV.equals(action)) pendingRemote = KeyEvent.KEYCODE_TV;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeImport();
        readLaunch(intent);
        // Keep the underlying HOME launch for Back after a remote shortcut.
        if (pendingRemote == 0) setIntent(intent);
        TvSheet.closeFor(this);
        Log.i(TAG, isHome(intent) ? "home" :
                requestList ? "list requested" : "launch");
        if (started && channels != null) routeLaunch();
    }

    // Also called after asynchronous loading, using the most recent launch.
    private void routeLaunch() {
        if (pendingRemote == KeyEvent.KEYCODE_GUIDE && (root.getWidth() == 0 || root.getHeight() == 0)) return;
        int remote = pendingRemote;
        pendingRemote = 0;
        if (remote != 0 && !RemoteService.canHandleKeys(this)) remote = 0;
        dismissGuide();
        clearBanner();
        root.removeCallbacks(held);
        centerHeld = false;
        if (requestList) {
            requestList = false;
            showChannelList();
            return;
        }
        if (selected != null) {
            setMenuVisible(false);
        } else {
            Channel last = playback.lastSuccessful(channels);
            if (last == null && (remote != 0 || isHome(getIntent()))) last = channels.get(0);
            if (last == null) showChannelList();
            else play(last);
        }
        if (remote == KeyEvent.KEYCODE_GUIDE) toggleGuide();
    }

    private void applyChannelFilter(Channel preferred) {
        if (!started || catalog == null) return;
        channels = ChannelEditor.visible(this, catalog);
        List<String> labels = new ArrayList<>();
        for (Channel channel : channels) {
            String label = stationLabels.get(channel.id);
            labels.add(label);
        }
        list.setAdapter(new ChannelAdapter(this, channels, labels, worker));
        list.setSelection(Math.max(0, channels.indexOf(preferred)));
    }

    private void editChannels() {
        if (channels == null) return;
        clearBanner();
        Channel target = highlighted();
        ChannelEditor.show(this, catalog, target, () -> applyChannelFilter(target));
    }

    private void openTracks(boolean focusAudio) {
        if (selected == null) return;
        clearBanner();
        tracks.show(this, player, focusAudio);
    }

    private void refreshListClock() {
        list.removeCallbacks(listMinute);
        list.postDelayed(listMinute, 60000 - System.currentTimeMillis() % 60000);
    }

    private void updateListings() {
        Runnable changed = () -> runOnUiThread(() -> {
            if (!started || channels == null) return;
            list.invalidateViews();
            if (guide != null) guide.reload();
            else if (bannerChannel != null) {
                loadBanner(bannerChannel);
            }
        });
        if (FinnishGuide.enabled(this)) FinnishGuide.refresh(getApplicationContext(), changed);
        ExtraGuide.refresh(getApplicationContext(), changed);
    }

    private void showRetry(int text) {
        message(text, R.string.retry, v -> refresh());
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST) {
            denied = results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED;
            if (started) refresh();
        }
    }

    private void readChannels(List<Channel> channels, List<String> labels, java.util.Set<Long> broadcast) {
        TvInputManager manager = getSystemService(TvInputManager.class);
        if (manager == null) throw new IllegalStateException();
        Map<String, CharSequence> tuners = new HashMap<>();
        for (TvInputInfo input : manager.getTvInputList()) {
            if (input.getType() == TvInputInfo.TYPE_TUNER) {
                CharSequence label = input.loadLabel(this);
                if ("TvStack".contentEquals(label == null ? "" : label)) label = getString(R.string.dvb);
                tuners.put(input.getId(), label == null ? input.getId() : label);
            }
        }
        // Filter locally because third-party TV provider queries may reject selection clauses.
        String[] columns = {Channels._ID, Channels.COLUMN_INPUT_ID, Channels.COLUMN_DISPLAY_NUMBER,
                Channels.COLUMN_DISPLAY_NAME, Channels.COLUMN_SEARCHABLE, Channels.COLUMN_SERVICE_TYPE, Channels.COLUMN_TYPE};
        try (Cursor rows = getContentResolver().query(Channels.CONTENT_URI, columns, null, null, null)) {
            if (rows == null) throw new IllegalStateException();
            while (rows.moveToNext()) {
                String input = rows.getString(1);
                if (tuners.containsKey(input) && rows.getInt(4) == 1
                        && Channels.SERVICE_TYPE_AUDIO_VIDEO.equals(rows.getString(5))) {
                    String type = rows.getString(6);
                    if (type != null && type.startsWith("TYPE_DVB_")) broadcast.add(rows.getLong(0));
                    channels.add(new Channel(rows.getLong(0), input, rows.getString(2), rows.getString(3)));
                }
            }
        }
        ChannelCatalog.prepare(this, channels);
        channels.sort(Channel.ORDER);
        for (Channel channel : channels) {
            labels.add(tuners.getOrDefault(channel.input, channel.input).toString());
        }
    }

    private void play(Channel channel) {
        if (!started || channels == null) return;
        dismissGuide();
        setMenuVisible(false);
        if (selected != channel) tracks.reset();
        selected = channel;
        trackButton.setEnabled(true);
        playback.play(channel);
        showInfo();
    }

    private Channel highlighted() {
        int position = list.getSelectedItemPosition();
        if (menu.isShown() && position >= 0 && position < channels.size()) return channels.get(position);
        return selected != null ? selected : channels.get(0);
    }

    private void adjacent(boolean up) {
        int index = channels.indexOf(highlighted());
        int size = channels.size();
        if (index < 0 && !up) index = 0;
        int next = up ? index + 1 : index - 1 + size;
        if (next >= size) next -= size;
        play(channels.get(next));
    }

    private void resetBanner() {
        banner.removeCallbacks(hideBanner);
        banner.removeCallbacks(commitNumber);
        digits = "";
        if (bannerLoader != null) bannerLoader.cancel();
        bannerChannel = null;
        bannerLogo = null;
        controlsOpen = false;
        if (expansionAnimator != null) expansionAnimator.cancel();
        expansion = 0f;
        banner.setExpansion(0f);
    }

    private void clearBanner() {
        resetBanner();
        banner.animate().cancel();
        banner.setAlpha(0f);
        banner.setVisibility(View.GONE);
    }

    private void fadeBanner() {
        banner.animate().alpha(0f).setDuration(160).withEndAction(this::clearBanner).start();
    }

    private void revealBanner() {
        // Reverse a pending fade from the current alpha, including during rapid channel changes.
        banner.animate().cancel();
        banner.setVisibility(View.VISIBLE);
        if (banner.getAlpha() < 1f) banner.animate().alpha(1f).setDuration(150).start();
        banner.removeCallbacks(hideBanner);
        if (!controlsOpen) banner.postDelayed(hideBanner, 1000L * getSharedPreferences("viewing", MODE_PRIVATE).getInt("duration", 4));
    }

    private void showInfo() {
        if (!hasResumed) return;
        Channel channel = highlighted();
        if (channel != bannerChannel) {
            resetBanner();
            bannerChannel = channel;
            if (bannerLoader == null) bannerLoader = new GuideLoader(this);
            bindBanner(channel, null, null);
        }
        revealBanner();
        loadBanner(channel);
    }

    private void loadBanner(Channel channel) {
        long time = System.currentTimeMillis();
        // GuideLoader cancels superseded queries and rejects late results, including artwork.
        bannerLoader.load(java.util.Collections.singletonList(channel), time, time + 6 * GuideLayout.HOUR,
                (index, row) -> {
                    if (bannerChannel != channel || !hasResumed) return;
                    if (row.logo != null) bannerLogo = row.logo;
                    GuideLayout.Program current = null, next = null;
                    long now = System.currentTimeMillis();
                    for (GuideLayout.Entry entry : row.entries) {
                        if (entry.program == null || entry.program.title.isEmpty()) continue;
                        if (entry.contains(now)) current = entry.program;
                        else if (entry.start > now) {
                            next = entry.program;
                            break;
                        }
                    }
                    bindBanner(channel, current, next);
                });
    }

    private void bindBanner(Channel channel, GuideLayout.Program current, GuideLayout.Program next) {
        if (!getSharedPreferences("viewing", MODE_PRIVATE).getBoolean("next", true)) next = null;
        banner.bind(channel.number, channel.name.isEmpty() ? getString(R.string.unnamed) : channel.name,
                bannerLogo, current == null ? "" : current.title, current == null ? 0 : current.start,
                current == null ? 0 : current.end, next == null ? "" : next.title,
                next == null ? 0 : next.start);
    }

    private void showNumber(String number, String message) {
        resetBanner();
        banner.bind(number, message, null, "", 0, 0, "", 0);
        revealBanner();
    }

    private void enterDigit(int digit) {
        String number = (digits.length() >= 6 ? "" : digits) + digit;
        showNumber(number, "");
        digits = number;
        banner.postDelayed(commitNumber, 1600);
    }

    private void selectNumber() {
        String number = digits.replaceFirst("^0+(?!$)", "");
        for (Channel channel : channels) {
            if (number.equals(channel.number.replaceFirst("^0+(?!$)", ""))) {
                play(channel);
                return;
            }
        }
        showNumber("", getString(R.string.unknown_number, digits));
    }

    private void toggleGuide() {
        clearBanner();
        if (guide != null) {
            dismissGuide();
            return;
        }
        updateListings();
        // Read the cursor before hiding the list. Only OK changes an active channel.
        Channel focus = highlighted();
        boolean needVideo = selected == null;
        guide = new GuideView(this, channels, focus, this::play, timers);
        setMenuVisible(false);
        guide.preview = true;
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(
                root.getWidth() * GuideView.VIDEO_WIDTH / 960,
                root.getHeight() * GuideView.VIDEO_HEIGHT / 540);
        size.leftMargin = root.getWidth() * GuideView.VIDEO_X / 960;
        size.topMargin = root.getHeight() * GuideView.VIDEO_Y / 540;
        player.setLayoutParams(size);
        root.addView(guide);
        guide.requestFocus();
        if (needVideo) {
            Channel last = playback.lastSuccessful(channels);
            selected = last == null ? focus : last;
            trackButton.setEnabled(true);
            playback.play(selected);
        }
    }

    private void dismissGuide() {
        if (guide == null) return;
        root.removeView(guide);
        guide = null;
        picture();
        updateTuningVisibility();
        if (menu.isShown()) list.requestFocus();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        updateTuningVisibility();
        if (focused && started && hasResumed) RemoteService.attach(this);
        else RemoteService.detach(this);
    }

    private boolean hasResumed;

    @Override protected void onResume() {
        super.onResume();
        Log.i(TAG, "resume");
        hasResumed = true;
        resumePlayback();
        RemoteService.attach(this);
    }

    private void resumePlayback() {
        if (started && hasResumed && !isFinishing()) {
            playback.resume(selected);
            timers.start();
        }
    }

    @Override protected void onPause() {
        Log.i(TAG, "pause");
        closeRestart();
        closeImport();
        timers.stop();
        playback.pause();
        hasResumed = false;
        clearBanner();
        RemoteService.detach(this);
        super.onPause();
    }

    @Override public boolean ready() {
        return started && hasWindowFocus() && channels != null && !isFinishing();
    }

    @Override public void onRemoteKey(int keyCode) {
        if (!ready()) return;
        if (keyCode == KeyEvent.KEYCODE_GUIDE) toggleGuide();
        if (keyCode == KeyEvent.KEYCODE_TV) {
            dismissGuide();
            clearBanner();
            if (selected == null) play(highlighted());
            else setMenuVisible(false);
        }
    }

    private void setMenuVisible(boolean visible) {
        menu.setVisibility(visible ? View.VISIBLE : View.GONE);
        updateTuningVisibility();
    }

    private void updateTuningVisibility() {
        playback.setFullscreen(hasWindowFocus() && guide == null && menu.getVisibility() == View.GONE);
    }

    private void showChannelList() {
        clearBanner();
        menu.getBackground().mutate().setAlpha(249);
        setMenuVisible(true);
        list.invalidateViews();
        refreshListClock();
        list.requestFocus();
        list.setSelection(Math.max(0, channels.indexOf(selected)));
    }

    private void addControl(List<String> labels, int label, Runnable action) {
        labels.add(getString(label));
        controlActions.add(action);
    }

    private void prepareControls() {
        List<String> labels = new ArrayList<>();
        controlActions.clear();
        List<TvTrackInfo> subtitles = player.getTracks(TvTrackInfo.TYPE_SUBTITLE);
        List<TvTrackInfo> audio = player.getTracks(TvTrackInfo.TYPE_AUDIO);
        if (subtitles != null && !subtitles.isEmpty()) {
            addControl(labels, R.string.track_subtitle, () -> openTracks(false));
        }
        if (audio != null && !audio.isEmpty()) {
            addControl(labels, R.string.track_audio, () -> openTracks(true));
        }
        addControl(labels, R.string.title, this::showChannelList);
        addControl(labels, R.string.bar_favorites, this::editChannels);
        addControl(labels, R.string.bar_settings, this::barSettings);
        if (playback.canShift()) addControl(labels, playback.shifted() ? R.string.resume_tv :
                R.string.pause_tv, () -> shift(!playback.shifted()));
        TvInputInfo input = currentInput();
        if (recordingActive() || (input != null && input.canRecord()))
            addControl(labels, recordingActive() ? R.string.record_stop : R.string.record_tv, this::record);
        controlLabels = labels.toArray(new String[0]);
        controlIndex = 0;
        banner.setControls(controlLabels, controlIndex);
    }

    private ChannelImport channelImport;

    private void closeImport() {
        if (channelImport != null) channelImport.close();
        channelImport = null;
    }

    private void iptv() {
        TvSheet.show(this, getString(R.string.iptv), new String[]{getString(R.string.iptv_import)}, 0, i -> {
            closeImport();
            channelImport = new ChannelImport(this, this::refresh);
            channelImport.open();
        });
    }

    private LiveRecording recording;

    private void offerRestart() {
        if (restartNotice != null || !ready() || recordingActive()
                || SystemClock.elapsedRealtime() < BOOT_MS
                || !restarts.allowed() || !RemoteService.canRestartDevice()) return;
        Log.w(TAG, "restart offered");
        clearBanner();
        restartSeconds = RESTART_NOTICE_SECONDS;
        TvSheet sheet = TvSheet.ask(this, R.string.restart_title,
                getString(R.string.restart_message, restartSeconds),
                new int[]{R.string.restart_cancel, R.string.restart_now}, index -> {
                    if (index == 1) restartDevice();
                    else restartCancelled();
                });
        restartNotice = sheet;
        sheet.setOnCancelListener(dialog -> restartCancelled());
        root.postDelayed(restartTick, 1000);
    }

    private void restartTick() {
        if (--restartSeconds <= 0) {
            restartDevice();
            return;
        }
        restartNotice.setMessage(getString(R.string.restart_message, restartSeconds));
        root.postDelayed(restartTick, 1000);
    }

    private void restartCancelled() {
        Log.i(TAG, "restart cancelled");
        restarts.cancelled();
        closeRestart();
    }

    private void closeRestart() {
        root.removeCallbacks(restartTick);
        TvSheet sheet = restartNotice;
        restartNotice = null;
        if (sheet != null) sheet.dismiss();
    }

    private void restartDevice() {
        closeRestart();
        // The input, the recording or the service may have changed during the notice.
        if (!hasResumed || !playback.inputStuck() || recordingActive()
                || !RemoteService.canRestartDevice() || !restarts.restarting()) return;
        RemoteService.restartDevice();
    }

    private boolean recordingActive() {
        return recording != null && recording.active();
    }

    private void record() {
        clearBanner();
        if (recordingActive()) {
            recording.stop();
            return;
        }
        TvInputInfo input = currentInput();
        if (input == null || !input.canRecord()) {
            TvSheet.message(this, R.string.record_tv, R.string.unsupported_input);
            return;
        }
        Channel target = selected;
        TvSheet.show(this, getString(R.string.record_confirm),
                new String[]{getString(android.R.string.cancel), target.name}, 0, i -> {
            if (i == 1 && selected == target && hasResumed && !recordingActive()) {
                recording = new LiveRecording(this);
                recording.begin(target);
            }
        });
    }

    private void shift(boolean pause) {
        clearBanner();
        if (!playback.shift(pause)) TvSheet.message(this, R.string.pause_tv, R.string.unsupported_input);
    }

    private TvInputInfo currentInput() {
        TvInputManager manager = getSystemService(TvInputManager.class);
        return manager == null || selected == null ? null : manager.getTvInputInfo(selected.input);
    }

    private void reception() {
        clearBanner();
        if (selected == null) return;
        List<String> items = new ArrayList<>();
        items.add(getString(playback.strength()));
        TvInputInfo input = currentInput();
        if (input != null && dvb.contains(selected.id)) {
            items.add(getString(R.string.teletext));
            if (input.createSetupIntent() != null) items.add(getString(R.string.scan_dvb));
        }
        TvSheet.show(this, selected.name, items, 0, i -> {
            if (i == 1) {
                player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TV_TELETEXT));
                player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TV_TELETEXT));
            } else if (i == 2) {
                try {
                    startActivity(input.createSetupIntent());
                } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                    TvSheet.message(this, R.string.scan_dvb, R.string.unsupported_input);
                }
            }
        });
    }

    private void picture() {
        if (guide != null || root.getWidth() == 0 || root.getHeight() == 0) return;
        int mode = getSharedPreferences("viewing", MODE_PRIVATE).getInt("aspect", 0);
        int w = root.getWidth(), h = root.getHeight();
        if (mode != 0) {
            float ratio = mode == 1 ? 4f / 3 : 16f / 9;
            w = Math.min(w, Math.round(h * ratio));
            h = Math.min(h, Math.round(w / ratio));
        }
        player.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
    }

    // Lists the languages of res/xml/locales.xml, each under its own name.
    @android.annotation.TargetApi(33)
    private void chooseLanguage() {
        android.os.LocaleList supported = new android.app.LocaleConfig(this).getSupportedLocales();
        if (supported == null) return;
        android.app.LocaleManager manager = getSystemService(android.app.LocaleManager.class);
        android.os.LocaleList chosen = manager.getApplicationLocales();
        List<java.util.Locale> languages = new ArrayList<>();
        for (int i = 0; i < supported.size(); i++) languages.add(supported.get(i));
        java.text.Collator order = java.text.Collator.getInstance(java.util.Locale.ROOT);
        languages.sort((a, b) -> order.compare(languageName(a), languageName(b)));
        String[] names = new String[languages.size() + 1];
        names[0] = getString(R.string.system_language);
        int focus = 0;
        for (int i = 0; i < languages.size(); i++) {
            names[i + 1] = languageName(languages.get(i));
            if (!chosen.isEmpty() && languages.get(i).equals(
                    supported.getFirstMatch(new String[]{chosen.get(0).toLanguageTag()}))) focus = i + 1;
        }
        TvSheet.show(this, getString(R.string.language), names, focus, i -> manager.setApplicationLocales(
                i == 0 ? android.os.LocaleList.getEmptyLocaleList()
                        : new android.os.LocaleList(languages.get(i - 1))));
    }

    private static String languageName(java.util.Locale language) {
        String name = language.getDisplayName(language);
        int first = name.offsetByCodePoints(0, 1);
        return name.substring(0, first).toUpperCase(language) + name.substring(first);
    }

    private void barSettings() {
        clearBanner();
        android.content.SharedPreferences prefs = getSharedPreferences("viewing", MODE_PRIVATE);
        boolean showNext = prefs.getBoolean("next", true);
        String[] choices = {getString(R.string.bar_duration),
                getString(showNext ? R.string.bar_hide_next : R.string.bar_show_next),
                getString(R.string.edit_channels), getString(R.string.aspect), getString(R.string.language),
                getString(R.string.reception), getString(R.string.iptv)};
        TvSheet.show(this, getString(R.string.bar_settings), choices, 0, index -> {
            if (index == 6) {
                iptv();
            } else if (index == 5) {
                reception();
            } else if (index == 4) {
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    chooseLanguage();
                } else startActivity(new Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS));
            } else if (index == 3) {
                TvSheet.show(this, choices[index], new String[]{getString(R.string.automatic), "4:3", "16:9"},
                        prefs.getInt("aspect", 0), i -> {
                            prefs.edit().putInt("aspect", i).apply();
                            picture();
                        });
            } else if (index == 2) {
                editChannels();
            } else if (index == 1) {
                prefs.edit().putBoolean("next", !showNext).apply();
                showInfo();
            } else {
                int[] seconds = {2, 4, 6, 8};
                String[] labels = new String[seconds.length];
                int focus = 1;
                for (int i = 0; i < seconds.length; i++) {
                    labels[i] = getString(R.string.bar_seconds, seconds[i]);
                    if (seconds[i] == prefs.getInt("duration", 4)) focus = i;
                }
                TvSheet.show(this, choices[0], labels, focus, i -> {
                    prefs.edit().putInt("duration", seconds[i]).apply();
                    showInfo();
                });
            }
        });
    }

    private void toggleControls() {
        if (!controlsOpen) {
            showInfo();
            prepareControls();
            banner.removeCallbacks(hideBanner);
            controlsOpen = true;
        } else {
            controlsOpen = false;
            revealBanner();
        }
        if (expansionAnimator != null) expansionAnimator.cancel();
        expansionAnimator = ValueAnimator.ofFloat(expansion, controlsOpen ? 1f : 0f);
        expansionAnimator.setDuration(220);
        expansionAnimator.addUpdateListener(animation -> {
            expansion = (float) animation.getAnimatedValue();
            banner.setExpansion(expansion);
        });
        expansionAnimator.start();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean up = event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled();
        if (key == KeyEvent.KEYCODE_BACK) {
            if (up) onBackPressed();
            return true;
        }
        if (channels == null) return super.dispatchKeyEvent(event);
        if (key == KeyEvent.KEYCODE_TV || key == KeyEvent.KEYCODE_GUIDE) {
            if (!RemoteService.canHandleKeys(this)) return super.dispatchKeyEvent(event);
            if (up) onRemoteKey(key);
            return true;
        }
        if (controlsOpen && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (up) {
                int step = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                controlIndex = (controlIndex + step + controlLabels.length) % controlLabels.length;
                banner.setControls(controlLabels, controlIndex);
            }
            return true;
        }
        boolean viewing = !menu.isShown() || list.hasFocus();
        if ((key == KeyEvent.KEYCODE_PROG_BLUE && hasWindowFocus() && (guide != null || viewing))
                || (key == KeyEvent.KEYCODE_DPAD_RIGHT && guide == null && viewing)) {
            if (up) toggleGuide();
            return true;
        }
        if (guide != null) return super.dispatchKeyEvent(event);
        if (key == KeyEvent.KEYCODE_MENU) {
            if (up && !menu.isShown() && selected != null && hasResumed) toggleControls();
            return true;
        }
        if (key == KeyEvent.KEYCODE_DPAD_LEFT && viewing) {
            if (up && !menu.isShown()) showChannelList();
            return true;
        }
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            if (up) enterDigit(key - KeyEvent.KEYCODE_0);
            return true;
        }
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (menu.isShown()) break;
                if (up) adjacent(key == KeyEvent.KEYCODE_DPAD_UP);
                return true;
            case KeyEvent.KEYCODE_MEDIA_RECORD:
                if (up) record();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (up) shift(key == KeyEvent.KEYCODE_MEDIA_PAUSE ||
                        (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && !playback.shifted()));
                return true;
            case KeyEvent.KEYCODE_TV_TELETEXT:
                if (selected != null && dvb.contains(selected.id)) return player.dispatchKeyEvent(event);
                if (up) TvSheet.message(this, R.string.teletext, R.string.unsupported_input);
                return true;
            case KeyEvent.KEYCODE_CAPTIONS:
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK:
                if (up) openTracks(key == KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK);
                return true;
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (up) adjacent(key == KeyEvent.KEYCODE_CHANNEL_UP);
                return true;
            case KeyEvent.KEYCODE_INFO:
                if (up) showInfo();
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (controlsOpen) {
                    if (up) controlActions.get(controlIndex).run();
                    return true;
                }
                if (!digits.isEmpty()) {
                    if (up) selectNumber();
                    return true;
                }
                if (menu.isShown()) break;
                if (key == KeyEvent.KEYCODE_DPAD_CENTER && event.getAction() == KeyEvent.ACTION_DOWN
                        && event.getRepeatCount() == 0) {
                    centerHeld = false;
                    root.removeCallbacks(held);
                    root.postDelayed(held, 1500);
                }
                if (event.getAction() == KeyEvent.ACTION_UP) root.removeCallbacks(held);
                if (up) {
                    if (key == KeyEvent.KEYCODE_DPAD_CENTER
                            && (centerHeld || event.getEventTime() - event.getDownTime() >= 1500)) {
                        clearBanner();
                        tracks.reset();
                        playback.restartCurrent();
                    } else {
                        toggleGuide();
                    }
                }
                return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (guide != null) dismissGuide();
        else if (controlsOpen) fadeBanner();
        else if (banner.isShown()) clearBanner();
        else if (menu.isShown() && selected != null) setMenuVisible(false);
        else if (!isHome(getIntent())) super.onBackPressed();
    }

    @Override protected void onStop() {
        Log.i(TAG, "stop");
        started = false;
        pendingRemote = 0;
        TvSheet.closeFor(this);
        unregisterReceiver(screen);
        list.removeCallbacks(listMinute);
        root.removeCallbacks(held);
        centerHeld = false;
        generation++;
        cancelReadTimeout();
        clearBanner();
        dismissGuide();
        if (recordingActive()) recording.stop();
        playback.stop();
        tracks.reset();
        selected = null;
        channels = null;
        catalog = null;
        stationLabels.clear();
        editButton.setEnabled(false);
        trackButton.setEnabled(false);
        menu.getBackground().setAlpha(255);
        setMenuVisible(true);
        super.onStop();
    }

    @Override protected void onDestroy() {
        Log.i(TAG, "destroy");
        if (bannerLoader != null) bannerLoader.close();
        worker.shutdownNow();
        super.onDestroy();
    }
}
