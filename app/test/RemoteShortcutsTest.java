package fi.rembo.openmewtv;

public final class RemoteShortcutsTest {
    public static void main(String[] args) {
        for (int key = -1; key <= 0xffff; key++) {
            boolean shortcut = key == 134 || key == 138 || key == 265 || key == 266;
            check(key, 0x0957, 0x0007, false, shortcut);
            check(key, 0x0957, 0x0007, true, false);
            check(key, 0x0958, 0x0007, false, false);
            check(key, 0x0957, 0x0008, false, false);
            check(key, 0, 0, false, false);
            check(key, 0, 0, true, false);
        }
    }

    private static void check(int key, int vendor, int product, boolean virtual, boolean expected) {
        if (RemoteShortcuts.isBlocked(key, vendor, product, virtual) != expected) {
            throw new AssertionError("key=" + key + ", vendor=" + vendor + ", product=" + product
                    + ", virtual=" + virtual + ", expected blocked=" + expected);
        }
    }
}
