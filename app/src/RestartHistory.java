package fi.rembo.openmewtv;

import android.content.SharedPreferences;

// Remembers the last automatic restart across boots. Uses the wall clock because it survives them.
final class RestartHistory {
    private static final String AT = "restart_at", PLAYED = "restart_played";
    private final SharedPreferences store;

    RestartHistory(SharedPreferences store) {
        this.store = store;
    }

    boolean allowed() {
        return RestartLimit.allowed(System.currentTimeMillis(), store.getLong(AT, 0), store.getBoolean(PLAYED, false));
    }

    // Returns false when the time cannot be stored. Restarting then could loop.
    boolean restarting() {
        return store.edit().putLong(AT, System.currentTimeMillis()).putBoolean(PLAYED, false).commit();
    }

    void cancelled() {
        store.edit().putLong(AT, System.currentTimeMillis()).putBoolean(PLAYED, true).apply();
    }

    void played() {
        long at = store.getLong(AT, 0), now = System.currentTimeMillis();
        if (at == 0 || (at <= now && store.getBoolean(PLAYED, false))) return;
        store.edit().putLong(AT, Math.min(at, now)).putBoolean(PLAYED, true).apply();
    }
}
