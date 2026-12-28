package local.shadefold;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.graphics.Rect;
import android.graphics.Region;
import android.util.DisplayMetrics;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.List;

public final class FoldService extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FoldPolicy policy = new FoldPolicy();
    private final Runnable inspect = this::check;
    private final Runnable watch = this::watchFocus;
    // First probe has no timer. These are fallback gaps only when SystemUI is still drawing.
    private static final int[] RETRY_MS = {8, 10, 12, 14, 16, 16, 16, 16, 24, 32, 40, 48};
    private static final int[] WAIT_FOCUS_MS = {8, 14, 16, 12, 8, 10, 16, 24};
    // These are short-lived wake-up hints only. No input filter, touch listener,
    // overlay, trigger broadcast or privileged API is installed by the app.
    private static final int[] EDGE_MS = {5,5,5,5,6,6,6,6,6,7,7,8,8,10,12,16,20,24};
    private int hintWindow = -1, cueKind, lastCue, metrics, barHints, metricsUsed, barUsed;
    private int ahead, cueHidden, cueVerified, cueMissed, cueBefore, staleSignals, duplicates;
    private long cueAt = -1, edgeSentAt = -1, lastEdge = -1000, lastBar = -1000;
    private long cueLead = -1, cueToAction = -1, metricToAction = -1, delivery = -1;
    private long nextOpenAt = -1;
    private static final String QS_ROOT = FoldPolicy.UI + ":id/qs_container_area_layout";
    private static final String QS_TILES = FoldPolicy.UI + ":id/personal_tiles_container";
    private int controlsSeen, transfers, transferAttempts, transferEarly, transferVerified;
    private long lastMarkerAt = -1, controlsAt = -1, lastControlScan = -1;
    private boolean checkControlTouch;
    private int fastChecks, clipHits, sideActions, stagedAtLookup, switchProbes;
    private long lastBurst = -1000;
    private int switchRetry;
    private long rootMs = -1, searchMs = -1;
    private long pendingAt = -1, lastProbeAt = -1, burstAt = -1, lastTriggerMs = -1;
    private long latestMs = -1, priorMs = -1, earlierMs = -1, maxMs, sumMs;
    private boolean hasFocusCandidate;
    private static final long EARLY_MS = 180;
    private final Region windowRegion = new Region();
    private final Rect rowBounds = new Rect();
    private int earlyProbes, earlyRows, beforeFocus, beforeVisible, earlyVerified;
    private long beforeFirstProbeMs = -1, lastLookupMs = -1, lastGuardMs = -1;
    private int lastMode;
    private long lastTransitionMs = -1;
    private final int[] modes = new int[3];
    private int retries, touchWindow = -1, events, windows, roots, opens, attempts, accepted, verified;
    private long touchTime = -1000, unfocusedAt = -1, lastMs = -1;
    private boolean connected;
    private int lastRows = -1, lastAvailable, lastAccepted, lastVerified;
    private final ServiceProbe probe = new ServiceProbe(() -> connected
            ? new int[]{lastRows,lastAvailable,lastVerified,verified} : null);
    private int connections;
    private static long now() { return SystemClock.uptimeMillis(); }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        clear();
        connections++;
        connected = true;
        lastRows = -1;
        lastAvailable = lastAccepted = lastVerified = 0;
        probe.attach(this);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || !connected) return;
        CharSequence pkg = e.getPackageName();
        if (pkg != null && !FoldPolicy.UI.contentEquals(pkg)) return;
        int type = e.getEventType(), id = e.getWindowId();
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED || type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            if (policy.waitingForShade() && id == policy.current()) {
                // Keep the deferred gate after a tile click only when this is
                // still the controls page and no notification is on screen.
                checkControlTouch = true;
                wake(now());
            } else {
                touchWindow = id; touchTime = now();
                policy.userTouched(id);
            }
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (id == policy.current() && id != -1 &&
                (e.getWindowChanges() & AccessibilityEvent.WINDOWS_CHANGE_REMOVED) != 0) {
                clear(); return;
            }
        } else if (pkg == null) return;
        if (policy.current() == -1 && id >= 0 && (type == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED && (e.getWindowChanges() &
                        (AccessibilityEvent.WINDOWS_CHANGE_ACTIVE | AccessibilityEvent.WINDOWS_CHANGE_BOUNDS)) != 0))) {
            hintWindow = id;
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                !policy.waitingForShade() && policy.current() == -1) {
            if (topEdgeWindow(id)) armBar(now());
            return;
        }
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                (!policy.waitingForShade() || id != policy.current())) return;
        events++;
        if (policy.settled() && type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        if (policy.waitingForShade() && id == policy.current()) {
            if (now()-lastBurst >= 180) {
                lastBurst = now();
                switchRetry = 2;
            }
            long due = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ? now()
                    : Math.max(now(), lastProbeAt + 10);
            wake(due);
            return;
        }
        long t = now();
        if (pendingAt < 0) {
            retries = 0;
            burstAt = t;
            schedule(t);
        } else if (pendingAt > t) {
            // Coalesce bursts without making a newly visible row wait for the fallback timer.
            // A new focused window gets an immediate check even before the next frame.
            boolean openingSignal = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                    (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
                     (e.getWindowChanges() & (AccessibilityEvent.WINDOWS_CHANGE_FOCUSED
                             | AccessibilityEvent.WINDOWS_CHANGE_ADDED
                             | AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
                             | AccessibilityEvent.WINDOWS_CHANGE_BOUNDS)) != 0);
            if (openingSignal || (hasFocusCandidate && id == policy.current())
                    || (!hasFocusCandidate && id >= 0 && type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)) {
                schedule(openingSignal ? t : Math.max(t, lastProbeAt + 4));
            }
        }
    }

    private boolean primed(long t) {
        return cueKind != 0 && cueAt >= 0 && t >= cueAt && t-cueAt < 170;
    }

    // A top system window is only a proxy for gesture start. Do not inspect
    // its content and never send it an action. Only a notification row qualifies.
    private boolean topStrip(AccessibilityWindowInfo w) {
        if (w.getDisplayId() != 0 || w.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) return false;
        DisplayMetrics d = getResources().getDisplayMetrics();
        w.getBoundsInScreen(rowBounds);
        return d.widthPixels > 0 && rowBounds.top == 0 && rowBounds.bottom > 0 &&
                rowBounds.bottom <= d.heightPixels/12 && rowBounds.width() >= d.widthPixels*3/4;
    }
    private boolean topEdgeWindow(int id) {
        if (id < 0 || !unlocked()) return false;
        for (AccessibilityWindowInfo w : getWindows()) if (w.getId()==id) return topStrip(w);
        return false;
    }
    private void armBar(long t) {
        if (policy.current()!=-1 || t-lastBar < 300 || primed(t)) return;
        lastBar=t; barHints++; cueKind=1; cueAt=t; retries=0; burstAt=t;
        schedule(t);
    }
    // Only the time, never a touch coordinate, can enter via the diagnostic
    // service dump. A stale, repeated, locked or already-open cue is inert.
    private void metric(String stamp, long wallNow) {
        if (!connected || stamp==null || stamp.length()!=13) return;
        long event;
        try { event=Long.parseLong(stamp); } catch (NumberFormatException ex) { return; }
        long delta=wallNow-event, t=now();
        if (delta < 0 || delta > 150) { staleSignals++; return; }
        if (t-lastEdge < 250) { duplicates++; return; }
        if (!unlocked()) return;
        lastEdge=t;
        metrics++;
        delivery=delta;
        if (policy.current()!=-1 || (touchWindow >= 0 && t-touchTime<400)) {
            cueMissed++; return;
        }
        if (primed(t)) return;
        cueAt=t;
        cueKind=2;
        edgeSentAt=t-delta;
        retries=0;
        if (pendingAt<0 || t-burstAt>170) burstAt=t;
        schedule(t);
    }
    private void wake(long due) {
        if (pendingAt < 0) { retries = 0; burstAt = now(); }
        schedule(due);
    }
    private void schedule(long due) {
        if (pendingAt >= 0 && pendingAt <= due) return;
        if (pendingAt >= 0) handler.removeCallbacks(inspect);
        pendingAt = due;
        handler.postDelayed(inspect, Math.max(0, due - now()));
    }

    private boolean unlocked() {
        return getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    // Only a recently presented, interactive, screen-sized system window can
    // qualify before focus. A heads-up strip or a small dialog is insufficient.
    private boolean newFullPanel(AccessibilityWindowInfo w) {
        long t = w.getTransitionTimeMillis();
        long delta = now() - t;
        return t > 0 && delta >= 0 && delta <= EARLY_MS && fullPanel(w);
    }
    private boolean fullPanel(AccessibilityWindowInfo w) {
        DisplayMetrics d = getResources().getDisplayMetrics();
        int width = d.widthPixels, height = d.heightPixels;
        if (width < 1 || height < 1) return false;
        w.getRegionInScreen(windowRegion);
        return windowRegion.contains(width/2, height/4) &&
                windowRegion.contains(width/2, 3*height/4) &&
                windowRegion.contains(width/5, height/2) &&
                windowRegion.contains(4*width/5, height/2);
    }
    private AccessibilityWindowInfo systemWindow(boolean allowEarly) {
        if (!unlocked()) return null;
        AccessibilityWindowInfo candidate = null;
        int bar = allowEarly ? hintWindow : -1;
        if (allowEarly) hintWindow=-1;
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getDisplayId() != 0 || w.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
            if (bar >= 0 && w.getId()==bar && topStrip(w)) {
                armBar(now());
                continue;
            }
            if (w.isFocused()) return w;
            if (allowEarly && candidate == null && newFullPanel(w)) candidate = w;
        }
        return candidate;
    }
    private boolean topPosition(AccessibilityNodeInfo node) {
        DisplayMetrics d = getResources().getDisplayMetrics();
        node.getBoundsInScreen(rowBounds);
        return rowBounds.top >= 0 && rowBounds.top < 2*d.heightPixels/3 &&
                rowBounds.bottom > rowBounds.top && rowBounds.bottom <= d.heightPixels &&
                rowBounds.left >= 0 && rowBounds.right <= d.widthPixels &&
                rowBounds.width() >= d.widthPixels/2 && rowBounds.contains(d.widthPixels/2, rowBounds.top);
    }
    // During QS_TO_NC the notification panel starts at +/- one display width.
    // Only the same top row may be acted on, and only after a confirmed QS page.
    private boolean acrossPanel(AccessibilityNodeInfo node) {
        DisplayMetrics d = getResources().getDisplayMetrics();
        node.getBoundsInScreen(rowBounds);
        int w = d.widthPixels, h = d.heightPixels;
        if (w <= 0 || rowBounds.top < 0 || rowBounds.top >= 2*h/3 ||
                rowBounds.bottom <= rowBounds.top || rowBounds.bottom > h ||
                rowBounds.left < -w || rowBounds.right > 2*w) return false;
        if (rowBounds.width() >= w/2 && rowBounds.width() <= w) return true;
        return clippedSide(node,w,h);
    }
    // View clips screen coordinates to the pager. An entering row can have
    // zero or even negative visible width while its local width is full.
    // Only accept a horizontal edge on a positively identified control page.
    @SuppressWarnings("deprecation")
    private boolean clippedSide(AccessibilityNodeInfo node, int w, int h) {
        boolean left = rowBounds.left == 0 && rowBounds.right >= -w/2 && rowBounds.right < w/2;
        boolean right = rowBounds.right == w && rowBounds.left > w/2 && rowBounds.left <= w+w/2;
        if (!left && !right) return false;
        node.getBoundsInParent(rowBounds);
        if (rowBounds.width() < w/2 || rowBounds.width() > w ||
                rowBounds.bottom <= rowBounds.top || rowBounds.bottom-rowBounds.top > h) return false;
        clipHits++;
        return true;
    }
    private void checkSwitchSoon() {
        if (switchRetry <= 0 || now() - lastBurst > 65) return;
        int delay = switchRetry-- == 2 ? 10 : 17;
        switchProbes++;
        schedule(Math.max(now(),lastProbeAt+delay));
    }
    private boolean marker(AccessibilityNodeInfo root, int id, String key) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(key);
        if (nodes != null) for (AccessibilityNodeInfo n : nodes) {
            if (n != null && n.getWindowId() == id && n.isVisibleToUser() &&
                    FoldPolicy.UI.contentEquals(n.getPackageName() == null ? "" : n.getPackageName())
                    && key.equals(n.getViewIdResourceName())) return true;
        }
        return false;
    }
    private boolean controlsShown(AccessibilityNodeInfo root, int id) {
        lastMarkerAt = now();
        return marker(root,id,QS_ROOT) || marker(root,id,QS_TILES);
    }
    private boolean stagedAllowed(AccessibilityWindowInfo w, AccessibilityNodeInfo n) {
        if (policy.fromControls() && policy.current() == w.getId() && w.isFocused())
            return policy.age(now()) <= EARLY_MS && fullPanel(w) && acrossPanel(n);
        return newFullPanel(w) && topPosition(n);
    }
    private boolean focused(int id) {
        AccessibilityWindowInfo w = systemWindow(false);
        return w != null && w.getId() == id;
    }
    // Never inspect another window's content while waiting for the shade to close.
    private void watchFocus() {
        if (!connected || policy.current() == -1) return;
        if (!unlocked()) { clear(); return; }
        boolean present = false, focused = false;
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getDisplayId() != 0) continue;
            if (w.getId() == policy.current()) { present = true; focused = w.isFocused(); }
        }
        if (!present) { clear(); return; }
        if (focused) {
            unfocusedAt = -1;
            // Some builds emit no changes while the pages are translating.
            // Reuse the focus watchdog for a bounded, low-rate fallback only.
            if (policy.waitingForShade() && now()-controlsAt < 15000 &&
                    now()-lastControlScan >= 190 && pendingAt < 0) wake(now());
        }
        else if (unfocusedAt < 0) unfocusedAt = now();
        else if (now() - unfocusedAt >= 450) { clear(); return; }
        handler.postDelayed(watch, 220);
    }
    private void again() {
        int[] gaps = hasFocusCandidate ? RETRY_MS : (primed(now()) ? EDGE_MS : WAIT_FOCUS_MS);
        if (retries >= gaps.length) return;
        // Measure from the start of the previous probe. Binder work may already
        // have consumed the interval, so do not add another full delay.
        long t = now();
        if (t - burstAt >= FoldPolicy.OPENING_MS) return;
        schedule(Math.max(t, lastProbeAt + gaps[retries++]));
    }
    private static boolean matches(AccessibilityNodeInfo node, int id) {
        return node != null && node.isEnabled() && node.getWindowId() == id &&
                FoldPolicy.isRow(node.getPackageName(), node.getViewIdResourceName());
    }
    private static boolean state(AccessibilityNodeInfo node, boolean full) {
        List<AccessibilityNodeInfo.AccessibilityAction> a = node.getActionList();
        boolean collapse = a.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE);
        boolean expand = a.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
        if (collapse != full || expand == full) return false;
        // PLG110 SystemUI explicitly marks these values in addition to its action list.
        if (Build.VERSION.SDK_INT < 36) return true;
        int actual = node.getExpandedState();
        return actual == (full ? AccessibilityNodeInfo.EXPANDED_STATE_FULL
                : AccessibilityNodeInfo.EXPANDED_STATE_COLLAPSED);
    }
    private void check() {
        pendingAt = -1;
        if (!connected) return;
        lastProbeAt = now();
        AccessibilityWindowInfo w = systemWindow(policy.current() == -1);
        hasFocusCandidate = w != null;
        if (w == null) {
            if (policy.current() == -1 && unlocked()) again();
            return;
        }
        // The status bar may become active before the notification panel.
        // Never consume the opening gate for this small window.
        if (policy.current()==-1 && primed(now()) && topStrip(w)) {
            hasFocusCandidate=false;
            again();
            return;
        }
        int id = w.getId();
        windows++;
        if (policy.current() != -1 && policy.current() != id && policy.settled()) return;
        boolean early = !w.isFocused();
        if (early) earlyProbes++;
        long foundAt = now();
        if (policy.current()==-1 && nextOpenAt<0) nextOpenAt=foundAt;
        // Do not let an unrelated pre-focus probe start or consume a shade session.
        if (!early && !begin(id, foundAt)) return;
        if (policy.waitingForShade()) lastControlScan = foundAt;
        if (touchWindow == id && now() - touchTime < 400) {
            if (early) begin(id, foundAt);
            policy.userTouched(id);
            return;
        }
        AccessibilityNodeInfo root = w.getRoot(0);
        if (root == null) { again(); return; }
        if (root.getWindowId() != id || root.getPackageName() == null
                || !FoldPolicy.UI.contentEquals(root.getPackageName())) {
            if (early) again();
            return;
        }
        roots++;
        long queryAt = now();
        List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByViewId(FoldPolicy.ROW);
        long locatedAt = now();
        int rows = 0, candidates = 0, i = 0;
        AccessibilityNodeInfo target = null;
        // The first eligible row is sufficient. Finish the UI counters after the action.
        int size = hits == null ? 0 : hits.size();
        for (; i < size; i++) {
            AccessibilityNodeInfo n = hits.get(i);
            if (!matches(n, id) || !n.isVisibleToUser()) continue;
            rows++;
            if (state(n,true)) {
                target = n;
                candidates++;
                i++;
                break;
            }
        }
        boolean staged = false;
        AccessibilityNodeInfo first = size == 0 ? null : hits.get(0);
        boolean allHidden = rows == 0;
        if (allHidden && hits != null) {
            for (AccessibilityNodeInfo n : hits) {
                if (n != null && n.isVisibleToUser()) { allHidden = false; break; }
            }
        }
        boolean hiddenTop = allHidden && matches(first,id) && state(first,true);
        // Keep the direct path free from any extra QS lookup when there is
        // already an eligible notification, including a newly laid-out row.
        boolean direct = hiddenTop && newFullPanel(w) && topPosition(first);
        if (!early && !policy.fromControls() && !policy.waitingForShade() &&
                allHidden && !direct && fullPanel(w) &&
                (lastMarkerAt < 0 || now()-lastMarkerAt >= 45) && controlsShown(root,id)) {
            if (policy.enterControls(id)) {
                controlsSeen++;
                controlsAt = lastControlScan = now();
            }
        }
        if (policy.waitingForShade()) {
            if (!w.isFocused() || !fullPanel(w)) return;
            if (checkControlTouch) {
                checkControlTouch = false;
                if (!allHidden || !controlsShown(root,id)) policy.userTouched(id);
                return;
            }
            boolean readyHidden = hiddenTop && acrossPanel(first);
            if (allHidden && !readyHidden) {
                if (now()-lastMarkerAt < 160 || controlsShown(root,id)) {
                    checkSwitchSoon();
                    return;
                }
            }
            policy.enterShade(foundAt);
            transfers++;
            retries = 0;
            burstAt = foundAt;
        }
        if (hiddenTop && stagedAllowed(w,first)) {
            target = first;
            staged = true;
            candidates = 1;
        }
        if (staged) stagedAtLookup++;
        if (target != null) {
            rootMs = queryAt - foundAt;
            searchMs = locatedAt - queryAt;
        }
        if (early) {
            if (target == null || target != hits.get(0) || !topPosition(target)) { again(); return; }
            earlyRows++;
        }
        if (early || staged) {
            // Before focus a disappearing candidate must not consume the
            // normal path. Only commit the gate after the fresh state check.
            if (!sendIfReady(target, id, w, early, staged, foundAt, locatedAt, rows, candidates)) {
                again();
                return;
            }
        } else if (!policy.ready(now(),rows,target != null)) {
            if (retries >= RETRY_MS.length && rows == 0) lastRows = 0;
            else again();
            return;
        } else {
            recordOpen(rows, candidates);
            if (target != null) sendIfReady(target, id, w, false, false, foundAt, locatedAt, rows, candidates);
        }
        for (; i < size; i++) {
            AccessibilityNodeInfo n = hits.get(i);
            if (!matches(n, id) || !n.isVisibleToUser()) continue;
            lastRows++;
            if (state(n,true)) lastAvailable++;
        }
    }
    private boolean begin(int id, long foundAt) {
        if (id != policy.current()) {
            checkControlTouch = false;
            lastMarkerAt = controlsAt = lastControlScan = -1;
        }
        if (!policy.start(id,foundAt)) return false;
        if (!handler.hasCallbacks(watch)) handler.postDelayed(watch,220);
        return true;
    }
    private void recordOpen(int rows, int candidates) {
        opens++;
        lastRows = rows;
        lastAvailable = candidates;
        lastAccepted = lastVerified = lastMode = 0;
        lastMs = -1;
    }
    private boolean sendIfReady(AccessibilityNodeInfo target, int id, AccessibilityWindowInfo w,
            boolean early, boolean staged, long foundAt, long locatedAt, int rows, int candidates) {
        AccessibilityWindowInfo current = systemWindow(early);
        if (current == null || current.getId() != id) return false;
        // A fresh by-ID lookup queries SystemUI directly. In the first 60 ms
        // of a focused opening, use that snapshot only for a still-invisible
        // first row returned within a very short interval. In every other case
        // re-query the same node. Never issue a second toggle.
        boolean fresh = staged && !early && !policy.fromControls() && current.isFocused()
                && !target.isVisibleToUser() && current.getTransitionTimeMillis() > 0
                && now() - current.getTransitionTimeMillis() <= 60
                && now() - locatedAt <= 2 && searchMs <= 12;
        if (!fresh && !target.refresh()) return false;
        if (!matches(target, id) || !state(target,true)) return false;
        boolean hidden = !target.isVisibleToUser();
        if (hidden && (!staged || !stagedAllowed(current,target))) return false;
        if (!current.isFocused() && (!early || !newFullPanel(current) || !topPosition(target))) return false;
        if (early || staged) {
            if (early && !begin(id,foundAt)) return false;
            if (!policy.ready(now(), Math.max(1,rows), true)) return false;
            recordOpen(rows,candidates);
        }
        long requestTime = now();
        if (policy.age(requestTime) > FoldPolicy.OPENING_MS) return false;
        attempts++;
        if (fresh) fastChecks++;
        if (policy.fromControls()) {
            transferAttempts++;
            if (hidden) {
                transferEarly++;
                target.getBoundsInScreen(rowBounds);
                if (rowBounds.width() < getResources().getDisplayMetrics().widthPixels/2) sideActions++;
            }
        }
        lastCue=0; cueLead=cueToAction=metricToAction=-1;
        if (cueKind!=0 && nextOpenAt>=cueAt && nextOpenAt-cueAt<=170 &&
                !policy.fromControls() && requestTime-cueAt<=320) {
            lastCue=cueKind;
            if (lastCue==2) { metricsUsed++; metricToAction=requestTime-edgeSentAt; }
            else barUsed++;
            cueLead=nextOpenAt-cueAt;
            if (cueLead>0) ahead++;
            if (hidden) cueHidden++;
            if (w.getTransitionTimeMillis()>cueAt) cueBefore++;
            cueToAction=requestTime-cueAt;
        }
        lastMs = policy.age(requestTime);
        lastTriggerMs = requestTime - burstAt;
        beforeFirstProbeMs = lastTriggerMs - lastMs;
        lastLookupMs = locatedAt - foundAt;
        lastGuardMs = requestTime - locatedAt;
        lastTransitionMs = w.getTransitionTimeMillis() <= 0 ? -1 : requestTime - w.getTransitionTimeMillis();
        int mode = (current.isFocused() ? 0 : 1) | (hidden ? 2 : 0);
        lastMode = mode;
        modes[2] = modes[1]; modes[1] = modes[0]; modes[0] = mode;
        if ((mode & 1) != 0) beforeFocus++;
        if ((mode & 2) != 0) beforeVisible++;
        earlierMs = priorMs;
        priorMs = latestMs;
        latestMs = lastMs;
        maxMs = Math.max(maxMs, lastMs);
        sumMs += lastMs;
        // Both actions toggle the same control on ColorOS. Never resend.
        if (target.performAction(AccessibilityNodeInfo.ACTION_COLLAPSE)) {
            accepted++;
            lastAccepted = 1;
            verifyLater(target,id,opens,0);
        }
        return true;
    }
    // Only re-read the same row's flags, never send a second action.
    private void verifyLater(AccessibilityNodeInfo target, int id, int session, int round) {
        handler.postDelayed(() -> {
            if (!connected || session != opens || policy.current() != id) return;
            if (focused(id) && target.refresh() && matches(target,id) &&
                    target.isVisibleToUser() && state(target,false)) {
                lastVerified = 1;
                verified++;
                if (lastCue!=0) cueVerified++;
                if (lastMode != 0) earlyVerified++;
                if (policy.fromControls()) transferVerified++;
            } else if (round == 0 || (policy.fromControls() && round < 5)) {
                verifyLater(target,id,session,round+1);
            }
        }, round == 0 ? 110 : (round == 1 ? 240 : 500));
    }
    @Override protected void dump(FileDescriptor fd, PrintWriter pw, String[] args) {
        boolean diagnostic=false;
        if (args != null) for (int j=0;j<args.length;j++) {
            if ("sf-swipe-test".equals(args[j])) diagnostic=true;
            if ("sf-panel-start".equals(args[j]) && j+1<args.length) {
                metric(args[j+1], System.currentTimeMillis());
                break;
            }
        }
        pw.println("SF_STATE ver=8 active="+(connected?1:0)+" connections="+connections+" events="+events+" windows="+windows+
                " roots="+roots+" opens="+opens+" attempts="+attempts+" accepted="+accepted+
                " verified="+verified+" rows="+lastRows+" candidates="+lastAvailable+
                " confirmed="+lastVerified+" latency="+lastMs+
                " latest="+latestMs+" prior="+priorMs+" earlier="+earlierMs+
                " avg="+(attempts==0?-1:sumMs/attempts)+" max="+(attempts==0?-1:maxMs)+
                " trigger="+lastTriggerMs+" wait="+beforeFirstProbeMs+" lookup="+lastLookupMs+
                " guard="+lastGuardMs+" transition="+lastTransitionMs+" probes="+earlyProbes+
                " preRows="+earlyRows+" preFocus="+beforeFocus+" preVisible="+beforeVisible+
                " preVerified="+earlyVerified+" mode="+modes[0]+" prevMode="+modes[1]+" oldMode="+modes[2]+
                " controlSeen="+controlsSeen+" armed="+(policy.waitingForShade()?1:0)+
                " switches="+transfers+" viaControl="+transferAttempts+" controlEarly="+transferEarly+
                " controlVerified="+transferVerified+" fast="+fastChecks+" rootMs="+rootMs+
                " searchMs="+searchMs+" clips="+clipHits+" clippedRequests="+sideActions+
                " stagedLookups="+stagedAtLookup+" switchProbes="+switchProbes+
                " wire="+(diagnostic?1:0)+" signals="+metrics+" barHints="+barHints+" relayed="+metricsUsed+
                " nativeUsed="+barUsed+" leadCount="+ahead+" beforeTransition="+cueBefore+
                " cueHidden="+cueHidden+" cueVerified="+cueVerified+" late="+cueMissed+
                " stale="+staleSignals+" dup="+duplicates+" cue="+lastCue+
                " leadMs="+cueLead+" cueMs="+cueToAction+" totalMs="+metricToAction+" relayMs="+delivery);
    }
    private void clear() {
        handler.removeCallbacksAndMessages(null);
        policy.reset();
        hintWindow=-1; cueKind=0; cueAt=edgeSentAt=nextOpenAt=-1;
        pendingAt = lastProbeAt = burstAt = -1;
        hasFocusCandidate = checkControlTouch = false;
        switchRetry = 0;
        lastBurst = -1000;
        lastMarkerAt = controlsAt = lastControlScan = -1;
        unfocusedAt = -1;
        touchWindow = -1; touchTime = -1000;
    }
    @Override public void onInterrupt() { clear(); }
    private void disconnected() {
        connected = false;
        probe.detach(this);
        clear();
    }
    @Override public boolean onUnbind(android.content.Intent intent) {
        disconnected();
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        disconnected();
        super.onDestroy();
    }
}
