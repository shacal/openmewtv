package fi.rembo.openmewtv;

final class RestartLimit {
    static final long GAP_MS = 30 * 60 * 1000;

    private RestartLimit() {}

    // A restart that did not bring a channel back is not repeated. A clock that has
    // moved backwards, for example before network time, also blocks a new restart.
    static boolean allowed(long now, long at, boolean played) {
        return at == 0 || (played && now - at >= GAP_MS);
    }
}
