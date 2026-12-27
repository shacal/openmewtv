package fi.rembo.openmewtv;

// Android KeyEvent values kept here so the state machine runs on a plain JVM.
final class RemoteKeys {
    static final int TV = 170;
    static final int GUIDE = 172;
    static final int DOWN = 0;
    static final int UP = 1;

    enum Result { PASS, CONSUME, DELIVER }

    static int mapKey(int key, int scanCode, int vendor, int product) {
        // RemoteG20 reports its guide button as TV.
        if (key == TV && scanCode == 362 && vendor == 0x0957 && product == 0x0007) {
            return GUIDE;
        }
        return key;
    }

    private static final class Press {
        final int device;
        final long downTime;

        Press(int device, long downTime) {
            this.device = device;
            this.downTime = downTime;
        }
    }

    private Press guide;
    private Press tv;

    void reset() {
        guide = tv = null;
    }

    Result handle(int key, int action, int repeats, int device, long downTime,
                  boolean canceled, boolean allowed) {
        if (key != GUIDE && key != TV) return Result.PASS;
        if (!allowed) {
            reset();
            return Result.PASS;
        }
        if (action != DOWN && action != UP) return Result.PASS;

        Press press = key == GUIDE ? guide : tv;
        if (press != null && press.device != device) return Result.PASS;
        if (action == DOWN && repeats == 0 && !canceled) {
            if (key == GUIDE) guide = new Press(device, downTime);
            else tv = new Press(device, downTime);
            return Result.CONSUME;
        }
        if (press == null || press.downTime != downTime) {
            return Result.PASS;
        }
        if (action == DOWN && !canceled) return Result.CONSUME;

        if (key == GUIDE) guide = null;
        else tv = null;
        return canceled ? Result.CONSUME : Result.DELIVER;
    }
}
