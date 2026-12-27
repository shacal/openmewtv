package fi.rembo.openmewtv;

final class LogoLight {
    private LogoLight() {}

    static int opacity(int[] argb) {
        long visible = 0;
        long dark = 0;
        for (int pixel : argb) {
            int alpha = pixel >>> 24;
            if (alpha == 0) continue;
            int red = (pixel >>> 16) & 255;
            int green = (pixel >>> 8) & 255;
            int blue = pixel & 255;
            int luma = (3 * red + 6 * green + blue) / 10;
            visible += alpha;
            // Count luma up to 64 as fully dark, tapering to zero at middle gray.
            dark += alpha * Math.max(0, Math.min(64, 128 - luma));
        }
        // Half-dark artwork gets full lift even with a bright background.
        return visible == 0 ? 0 : (int) Math.min(235, 235 * dark / (32 * visible));
    }
}
