package fi.rembo.openmewtv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class WatchTimers {
    private final WatchPlan plan = new WatchPlan();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences store;
    private final Activity owner;
    private final Runnable changed;
    private final Supplier<List<Channel>> catalog;
    private final Consumer<Channel> play;
    private TvSheet notice;
    private boolean active;
    private long announced;
    private final Runnable tick = this::check;

    WatchTimers(Activity owner, Supplier<List<Channel>> catalog, Consumer<Channel> play, Runnable changed) {
        this.changed = changed;
        this.owner = owner;
        this.catalog = catalog;
        this.play = play;
        store = owner.getSharedPreferences("watch", 0);
        store.getAll().forEach((time, key) -> plan.events.put(Long.parseLong(time), (String) key));
    }

    private void save() {
        SharedPreferences.Editor edit = store.edit().clear();
        plan.events.forEach((time, key) -> edit.putString(time.toString(), key));
        edit.apply();
        changed.run();
    }

    boolean marked(Channel channel, long start) {
        return plan.marked(channel, start);
    }

    void toggle(Channel channel, long start) {
        boolean conflict = plan.events.containsKey(start) && !marked(channel, start);
        if (conflict) {
            TvSheet.show(owner, owner.getString(R.string.watch_replace),
                    new String[]{owner.getString(android.R.string.cancel), channel.name}, 0,
                    i -> { if (i == 1 && start > System.currentTimeMillis()) change(channel, start); });
        } else change(channel, start);
    }

    private void change(Channel channel, long start) {
        boolean added = plan.toggle(channel, start);
        save();
        Toast.makeText(owner, added ? R.string.watch_added : R.string.watch_removed, Toast.LENGTH_SHORT).show();
        check();
    }

    void stop() {
        active = false;
        main.removeCallbacks(tick);
        closeNotice();
    }

    void start() {
        if (!active) {
            long now = System.currentTimeMillis();
            if (plan.next() < now) {
                plan.discardMissed(now);
                save();
            }
            active = true;
        }
        check();
    }

    private void closeNotice() {
        if (notice != null) notice.dismiss();
        notice = null;
        announced = 0;
    }

    private void check() {
        main.removeCallbacks(tick);
        if (!active || owner.isFinishing() || !owner.getSystemService(PowerManager.class).isInteractive()) {
            stop();
            return;
        }
        long start = plan.next();
        if (start != announced) closeNotice();
        if (start == Long.MAX_VALUE) return;
        long remaining = start - System.currentTimeMillis();
        if (remaining > WatchPlan.NOTICE) {
            main.postDelayed(tick, Math.min(60000, remaining - WatchPlan.NOTICE));
            return;
        }
        List<Channel> all = catalog.get();
        Channel target = null;
        if (all != null) for (Channel c : all) if (marked(c, start)) target = c;
        if (remaining <= 0) {
            closeNotice();
            plan.events.remove(start);
            save();
            if (target != null && remaining > -2000) {
                TvSheet.closeFor(owner);
                play.accept(target);
            }
            main.post(tick);
            return;
        }
        if (target != null && announced != start) {
            announced = start;
            TvSheet.closeFor(owner);
            Channel channel = target;
            notice = TvSheet.show(owner, channel.name, new String[]{owner.getString(R.string.watch_cancel),
                    owner.getString(R.string.watch_keep)}, 0, i -> {
                if (i == 0 && marked(channel, start)) change(channel, start);
            });
            notice.setOnCancelListener(dialog -> {
                if (marked(channel, start)) change(channel, start);
            });
        }
        if (notice != null && notice.isShowing())
            notice.setTitle(owner.getString(R.string.watch_soon, target == null ? "" : target.name,
                    (remaining + 999) / 1000));
        main.postDelayed(tick, Math.min(remaining, 1000));
    }
}
