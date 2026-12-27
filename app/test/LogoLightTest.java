package fi.rembo.openmewtv;

public final class LogoLightTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int navy = 0xff102040;
        int white = 0xffffffff;
        check(LogoLight.opacity(new int[0]) == 0, "empty artwork");
        check(LogoLight.opacity(new int[]{0x00000000, 0x00ffffff}) == 0, "transparent");
        check(LogoLight.opacity(new int[]{white, 0xfff0f0f0, 0}) == 0, "bright mark");
        check(LogoLight.opacity(new int[]{navy, 0x00ffffff}) == 235, "dark mark");
        check(LogoLight.opacity(new int[]{0xff808080}) == 0, "middle gray");
        int mixed = LogoLight.opacity(new int[]{navy, white, white, white});
        check(mixed > 100 && mixed < 235, "dark foreground on white");
    }
}
