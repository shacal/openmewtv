package fi.rembo.openmewtv;

public final class RestartLimitTest {
    public static void main(String[] args) {
        long at = 1_800_000_000_000L, gap = RestartLimit.GAP_MS;
        assert gap == 1_800_000;
        assert RestartLimit.allowed(at, 0, false);
        assert !RestartLimit.allowed(at + gap - 1, at, true);
        assert RestartLimit.allowed(at + gap, at, true);
        assert !RestartLimit.allowed(at + 100 * gap, at, false) : "a restart without a picture repeats";
        assert !RestartLimit.allowed(0, at, true) : "clock moved backwards";
        System.out.println("restart limit checked");
    }
}
