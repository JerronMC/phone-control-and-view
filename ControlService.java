package app.pcv;
import android.accessibilityservice.*;
import android.graphics.Path;
import java.util.*;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;

public class ControlService extends AccessibilityService {
    static volatile ControlService self;
    @Override protected void onServiceConnected() { self = this; }
    @Override public void onDestroy() { self = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    void handle(String cmd) {
        String[] p = cmd.split(" ");
        if (p[0].equals("B")) performGlobalAction(GLOBAL_ACTION_BACK);
        else if (p[0].equals("H")) performGlobalAction(GLOBAL_ACTION_HOME);
        else if (p[0].equals("R")) performGlobalAction(GLOBAL_ACTION_RECENTS);
        else if (p[0].equals("N")) performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
        else if (p[0].equals("Q")) performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        else if (p[0].equals("P")) {
            DisplayMetrics m = new DisplayMetrics();
            getSystemService(DisplayManager.class).getDisplay(0).getRealMetrics(m);
            for (int i = 1; i + 3 < p.length; i += 4) {
                int key = Integer.parseInt(p[i]);
                float x = at(p[i + 1], m.widthPixels), y = at(p[i + 2], m.heightPixels);
                boolean down = p[i + 3].equals("1");
                Finger f = fingers.get(key);
                if (f == null) {
                    if (!down) continue;
                    f = new Finger(); f.x = x; f.y = y; fingers.put(key, f);
                }
                f.tx = x; f.ty = y; f.down = down;
            }
            pump();
        }
    }
    static class Finger { float x, y, tx, ty; boolean down; GestureDescription.StrokeDescription s; }
    private final Map<Integer, Finger> fingers = new LinkedHashMap<>();
    private boolean busy;
    void release() { for (Finger f : fingers.values()) f.down = false; pump(); }
    private void pump() {
        if (busy || fingers.isEmpty()) return;
        GestureDescription.Builder b = new GestureDescription.Builder();
        int n = 0;
        for (Iterator<Finger> it = fingers.values().iterator(); it.hasNext() && n < 10; n++) {
            Finger f = it.next();
            Path path = new Path();
            path.moveTo(f.x, f.y);
            if (f.x != f.tx || f.y != f.ty) path.lineTo(f.tx, f.ty);
            f.s = f.s == null ? new GestureDescription.StrokeDescription(path, 0, 20, f.down) : f.s.continueStroke(path, 0, 20, f.down);
            f.x = f.tx; f.y = f.ty;
            b.addStroke(f.s);
            if (!f.down) it.remove();
        }
        busy = dispatchGesture(b.build(), new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) { busy = false; pump(); }
            @Override public void onCancelled(GestureDescription g) { busy = false; fingers.clear(); }
        }, null);
        if (!busy) fingers.clear();
    }
    static float at(String v, int size) { return Math.max(0, Math.min(1, Float.parseFloat(v))) * (size - 1); }
}
