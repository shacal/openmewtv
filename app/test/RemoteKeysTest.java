package fi.rembo.openmewtv;

import static fi.rembo.openmewtv.RemoteKeys.*;
import static fi.rembo.openmewtv.RemoteKeys.Result.*;

public final class RemoteKeysTest {
    private static void expect(Result expected, Result actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static void expectKey(int expected, int actual) {
        if (expected != actual) throw new AssertionError("Expected key " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        RemoteKeys keys = new RemoteKeys();
        int mapped = mapKey(TV, 362, 0x0957, 0x0007);
        expectKey(GUIDE, mapped);
        expect(CONSUME, keys.handle(mapped, DOWN, 0, 1, 5, false, true));
        expect(DELIVER, keys.handle(mapped, UP, 0, 1, 5, false, true));
        expectKey(TV, mapKey(TV, 361, 0x0957, 0x0007));
        expectKey(TV, mapKey(TV, 362, 0x0958, 0x0007));
        expectKey(TV, mapKey(TV, 362, 0x0957, 0x0008));
        expectKey(GUIDE, mapKey(GUIDE, 362, 0x0957, 0x0007));
        expectKey(3, mapKey(3, 362, 0x0957, 0x0007));

        expect(PASS, keys.handle(3, DOWN, 0, 1, 10, false, true));
        for (int key : new int[] {170, 172}) {
            expect(PASS, keys.handle(key, DOWN, 0, 1, 10, false, false));
            expect(PASS, keys.handle(key, DOWN, 1, 1, 10, false, true));
            expect(PASS, keys.handle(key, UP, 0, 1, 10, false, true));

            expect(CONSUME, keys.handle(key, DOWN, 0, 1, 10, false, true));
            expect(PASS, keys.handle(key, 2, 0, 1, 10, false, true));
            expect(PASS, keys.handle(key, DOWN, 0, 2, 10, false, true));
            expect(PASS, keys.handle(key, DOWN, 1, 2, 10, false, true));
            expect(PASS, keys.handle(key, UP, 0, 2, 10, false, true));
            expect(PASS, keys.handle(key, UP, 0, 1, 11, false, true));
            expect(CONSUME, keys.handle(key, DOWN, 2, 1, 10, false, true));
            expect(DELIVER, keys.handle(key, UP, 0, 1, 10, false, true));
            expect(PASS, keys.handle(key, UP, 0, 1, 10, false, true));

            expect(CONSUME, keys.handle(key, DOWN, 0, 1, 20, false, true));
            expect(CONSUME, keys.handle(key, UP, 0, 1, 20, true, true));
            expect(PASS, keys.handle(key, UP, 0, 1, 20, false, true));
        }

        expect(CONSUME, keys.handle(GUIDE, DOWN, 0, 1, 30, false, true));
        expect(PASS, keys.handle(TV, UP, 0, 1, 30, false, true));
        expect(CONSUME, keys.handle(TV, DOWN, 0, 1, 31, false, true));
        expect(DELIVER, keys.handle(GUIDE, UP, 0, 1, 30, false, true));
        expect(PASS, keys.handle(TV, DOWN, 1, 1, 31, false, false));
        expect(PASS, keys.handle(TV, UP, 0, 1, 31, false, true));

        expect(CONSUME, keys.handle(GUIDE, DOWN, 0, 1, 40, false, true));
        expect(PASS, keys.handle(3, DOWN, 0, 1, 41, false, false));
        expect(DELIVER, keys.handle(GUIDE, UP, 0, 1, 40, false, true));

        expect(CONSUME, keys.handle(GUIDE, DOWN, 0, 1, 40, false, true));
        keys.reset(); // Screen off and back on between events.
        expect(PASS, keys.handle(GUIDE, UP, 0, 1, 40, false, true));
    }
}
