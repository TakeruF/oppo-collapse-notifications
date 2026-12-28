package local.shadefold;

/** Per opening gate, using only a transient window identifier and elapsed time. */
final class FoldPolicy {
    static final String UI = "com.android.systemui";
    static final String ROW = UI + ":id/expandableNotificationRow";
    static final int NONE = -1;
    static final long OPENING_MS = 320;
    private int window = NONE;
    private boolean finished, controls, fromControls;
    private long openedAt;

    static boolean isRow(CharSequence pkg, String id) {
        return pkg != null && UI.contentEquals(pkg) && ROW.equals(id);
    }
    boolean start(int id, long now) {
        if (id == NONE) return false;
        if (window != id) {
            window = id;
            openedAt = now;
            finished = controls = fromControls = false;
        }
        if (!controls && age(now) > OPENING_MS) finished = true;
        return !finished;
    }
    // ColorOS uses a single SystemUI window for the two pages. Only a
    // positively identified Quick Settings page can defer the opening gate.
    boolean enterControls(int id) {
        if (id == NONE || id != window || finished || fromControls || controls) return false;
        controls = true;
        return true;
    }
    boolean waitingForShade() { return controls && !finished; }
    boolean fromControls() { return fromControls; }
    void enterShade(long now) {
        if (!waitingForShade()) return;
        controls = false;
        fromControls = true;
        openedAt = now;
    }
    long age(long now) { return now - openedAt; }
    boolean ready(long now, int rows, boolean expanded) {
        if (window == NONE || controls || finished || age(now) > OPENING_MS || rows == 0) return false;
        if (!expanded && age(now) < 105) return false;
        finished = true;
        return true;
    }
    void userTouched(int id) { if (id == window) finished = true; }
    boolean settled() { return finished; }
    void reset() { window = NONE; controls = fromControls = finished = false; }
    int current() { return window; }
}
