package fi.rembo.openmewtv;

final class RemoteShortcuts {
    private RemoteShortcuts() {}

    static boolean isBlocked(int key, int vendor, int product, boolean virtual) {
        if (virtual || vendor != 0x0957 || product != 0x0007) return false;

        // Strong's RemoteG20 key layout.
        switch (key) {
            case 265: // STEM_1: Netflix
            case 266: // STEM_2: YouTube
            case 138: // F8: Prime
            case 134: // F4: Google Play
                return true;
            default:
                return false;
        }
    }
}
