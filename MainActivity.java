package app.pcv;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.util.Rational;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.cert.X509Certificate;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.webrtc.*;

public class MainActivity extends Activity {
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService sender = Executors.newSingleThreadExecutor();
    volatile Socket socket;
    volatile DataOutputStream out;
    volatile int session;
    boolean wantControl, asking;
    String screen = "";
    TextView info;
    LinearLayout bar;
    SurfaceViewRenderer view;
    Rtc rtc; TextView stats, floating; FrameLayout holder; LinearLayout box;
    int vw = 9, vh = 16, nextKey;
    final android.util.SparseIntArray keys = new android.util.SparseIntArray();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        if (HostService.running) waiting(); else home();
        ui.post(new Runnable() {
            public void run() { poll(); measure(); ui.postDelayed(this, 500); }
        });
    }

    LinearLayout page(String name) {
        screen = name;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(48, 48, 48, 48);
        l.setBackgroundColor(0xFF101322);
        l.setAlpha(0);
        l.animate().alpha(1).setDuration(300);
        setContentView(l);
        return l;
    }
    TextView text(LinearLayout l, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 16, 0, 16);
        l.addView(t);
        return t;
    }
    Button button(LinearLayout l, String s, Runnable r) {
        Button x = new Button(this);
        x.setText(s);
        x.setOnClickListener(v -> r.run());
        l.addView(x);
        return x;
    }

    void home() {
        LinearLayout l = page("home");
        text(l, "Phone Control and View", 26);
        text(l, "Both phones must be on the same Wi-Fi.\nOnly share with someone you know and trust.", 14);
        button(l, "Share my screen", this::pick);
        button(l, "Connect to another phone", this::join);
    }
    void pick() {
        LinearLayout l = page("pick");
        text(l, "Pick Mode", 24);
        button(l, "Generate Code: View Mode", () -> capture(false));
        button(l, "Generate Code: Control Mode", () -> {
            if (ControlService.self != null) capture(true);
            else {
                Toast.makeText(this, "Turn on the Phone Control and View accessibility service, then try again", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        button(l, "Back", this::home);
    }
    void capture(boolean c) {
        wantControl = c;
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 2);
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 2 || res != RESULT_OK) return;
        startForegroundService(new Intent(this, HostService.class).putExtra("data", data).putExtra("control", wantControl));
        ui.postDelayed(this::waiting, 300);
    }
    void waiting() {
        LinearLayout l = page("wait");
        text(l, HostService.control ? "Control Mode" : "View Mode", 20);
        text(l, HostService.code, 48);
        l.addView(new ProgressBar(this));
        info = text(l, HostService.status, 16);
        button(l, "Cancel / Disconnect", () -> { stopService(new Intent(this, HostService.class)); home(); });
    }
    void poll() {
        if (!screen.equals("wait")) return;
        if (!HostService.running) { home(); return; }
        info.setText(HostService.status);
        String p = HostService.pending;
        if (p == null || asking) return;
        asking = true;
        new AlertDialog.Builder(this)
            .setTitle(HostService.control ? "Allow this phone to SEE and CONTROL yours?" : "Allow this phone to SEE your screen?")
            .setMessage(p + "\n\nAllow only if the Security ID matches the one on the other phone.")
            .setCancelable(false)
            .setPositiveButton("Allow", (d, w) -> { HostService.answer = true; asking = false; })
            .setNegativeButton("Reject", (d, w) -> { HostService.answer = false; asking = false; })
            .show();
    }

    void join() {
        LinearLayout l = page("join");
        EditText e = new EditText(this);
        e.setHint("6-digit code");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.GRAY);
        e.setGravity(Gravity.CENTER);
        l.addView(e);
        button(l, "Connect", () -> {
            String c = e.getText().toString();
            if (c.length() == 6) connect(c);
        });
        button(l, "Back", this::home);
    }

    void connect(String code) {
        LinearLayout l = page("connecting");
        l.addView(new ProgressBar(this));
        TextView t = text(l, "Looking for host...", 18);
        final int my = ++session;
        button(l, "Cancel", this::leave);
        new Thread(() -> {
            try {
                InetAddress host;
                try (DatagramSocket u = new DatagramSocket()) {
                    u.setBroadcast(true);
                    u.setSoTimeout(5000);
                    byte[] q = ("PCV?" + code).getBytes();
                    u.send(new DatagramPacket(q, q.length, InetAddress.getByName("255.255.255.255"), 47800));
                    DatagramPacket r = new DatagramPacket(new byte[16], 16);
                    u.receive(r);
                    host = r.getAddress();
                }
                SSLContext c = SSLContext.getInstance("TLS");
                c.init(null, new TrustManager[]{new X509TrustManager() {
                    // Self-signed: the host owner verifies the Security ID by eye before approving.
                    public void checkClientTrusted(X509Certificate[] a, String s) {}
                    public void checkServerTrusted(X509Certificate[] a, String s) {}
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }}, null);
                SSLSocket s = (SSLSocket) c.getSocketFactory().createSocket(host, 47801);
                if (my != session) { s.close(); return; }
                s.setTcpNoDelay(true);
                socket = s;
                s.startHandshake();
                String print = HostService.fingerprint(s.getSession().getPeerCertificates()[0]);
                DataOutputStream o = new DataOutputStream(s.getOutputStream());
                o.writeUTF(code);
                o.flush();
                ui.post(() -> t.setText("Waiting for approval\nSecurity ID: " + print));
                DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                if (!in.readBoolean()) throw new IOException("Host rejected the request");
                boolean control = in.readBoolean();
                out = o;
                ui.post(() -> { if (my == session) viewer(control); });
                CountDownLatch ready = new CountDownLatch(1);
                ui.post(ready::countDown);
                ready.await();
                if (my != session || rtc == null) return;
                Rtc r = rtc;
                r.remote(SessionDescription.Type.OFFER, in.readUTF());
                o.writeUTF(r.local(false));
                o.flush();
                while (in.read() >= 0) {}
                throw new IOException("Host ended the session");
            } catch (Exception ex) {
                ui.post(() -> {
                    if (my != session) return;
                    Toast.makeText(this, "Disconnected: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                    leave();
                });
            }
        }).start();
    }

    void viewer(boolean control) {
        LinearLayout l = page("view");
        l.setPadding(0, 40, 0, 40);
        startForegroundService(new Intent(this, KeepService.class));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stats = text(l, "Measuring...", 12);
        holder = new FrameLayout(this);
        l.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1));
        rtc = new Rtc(this);
        view = new SurfaceViewRenderer(this);
        view.init(Rtc.egl.getEglBaseContext(), new RendererCommon.RendererEvents() {
            public void onFirstFrameRendered() {}
            public void onFrameResolutionChanged(int w, int h, int rot) {
                ui.post(() -> { vw = rot % 180 == 0 ? w : h; vh = rot % 180 == 0 ? h : w; if (view != null) view.requestLayout(); });
            }
        });
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);
        rtc.sink = view;
        holder.addView(view, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        l.addView(bar);
        if (control) {
            String[][] nav = {{"△", "B"}, {"◯", "H"}, {"□", "R"}, {"🔔", "N"}, {"⚙", "Q"}};
            for (String[] k : nav) small(k[0], () -> send(k[1]));
            view.setOnTouchListener((v, e) -> { touch(e); return true; });
        } else {
            small("Float", this::floatWindow);
            small("PiP", () -> {
                try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(vw, vh)).build()); }
                catch (RuntimeException e) { Toast.makeText(this, "PiP not available", Toast.LENGTH_SHORT).show(); }
            });
        }
        small("✕", this::leave);
    }
    void touch(MotionEvent e) {
        int act = e.getActionMasked(), idx = e.getActionIndex();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) keys.put(e.getPointerId(idx), ++nextKey);
        StringBuilder s = new StringBuilder("P");
        for (int i = 0; i < e.getPointerCount(); i++) {
            boolean up = act == MotionEvent.ACTION_CANCEL || i == idx && (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_POINTER_UP);
            s.append(' ').append(keys.get(e.getPointerId(i))).append(' ').append(e.getX(i) / view.getWidth())
             .append(' ').append(e.getY(i) / view.getHeight()).append(up ? " 0" : " 1");
        }
        send(s.toString());
    }
    void floatWindow() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        WindowManager wm = getWindowManager();
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xEE101322);
        TextView top = text(box, "≡ drag  |  tap to return", 13);
        holder.removeView(view);
        int w = getResources().getDisplayMetrics().widthPixels / 2;
        box.addView(view, new LinearLayout.LayoutParams(w, w * vh / vw));
        TextView grip = text(box, "resize ◢", 16);
        grip.setGravity(Gravity.END);
        float[] d = new float[5];
        top.setOnTouchListener((v, e) -> {
            if (e.getAction() == 0) { d[0] = e.getRawX(); d[1] = e.getRawY(); d[2] = p.x; d[3] = p.y; }
            else {
                p.x = (int) (d[2] + e.getRawX() - d[0]); p.y = (int) (d[3] + e.getRawY() - d[1]);
                if (box != null) wm.updateViewLayout(box, p);
                if (e.getAction() == 1 && Math.hypot(e.getRawX() - d[0], e.getRawY() - d[1]) < 20) {
                    dock();
                    startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                }
            }
            return true;
        });
        grip.setOnTouchListener((v, e) -> {
            if (e.getAction() == 0) { d[0] = e.getRawX(); d[4] = view.getWidth(); }
            else {
                int nw = (int) Math.max(200, d[4] + e.getRawX() - d[0]);
                view.setLayoutParams(new LinearLayout.LayoutParams(nw, nw * vh / vw));
            }
            return true;
        });
        wm.addView(box, p);
        moveTaskToBack(true);
    }
    void dock() {
        if (box == null) return;
        box.removeView(view);
        getWindowManager().removeView(box);
        box = null;
        holder.addView(view, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }
    void closeViewer() {
        dock();
        if (rtc != null) { rtc.pc.dispose(); rtc = null; }
        if (view != null) { view.release(); view = null; }
        stopService(new Intent(this, KeepService.class));
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void measure() {
        if (rtc == null) return;
        TextView t = stats;
        rtc.pc.getStats(report -> {
            String ping = "?", fps = "?", res = "?";
            for (RTCStats x : report.getStatsMap().values()) {
                java.util.Map<String, Object> m = x.getMembers();
                if (x.getType().equals("inbound-rtp") && "video".equals(m.get("kind"))) {
                    if (m.get("framesPerSecond") != null) fps = String.valueOf(Math.round((Double) m.get("framesPerSecond")));
                    if (m.get("frameWidth") != null) res = m.get("frameWidth") + "x" + m.get("frameHeight");
                }
                if (x.getType().equals("candidate-pair") && Boolean.TRUE.equals(m.get("nominated")) && m.get("currentRoundTripTime") != null)
                    ping = Math.round((Double) m.get("currentRoundTripTime") * 1000) + " ms";
            }
            String line = "Ping " + ping + "  |  FPS " + fps + "  |  " + res;
            ui.post(() -> t.setText(line));
        });
    }
    void small(String s, Runnable r) {
        Button b = button(bar, s, r);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
    }
    void send(String cmd) {
        DataOutputStream o = out;
        if (o != null) sender.execute(() -> { try { o.writeUTF(cmd); o.flush(); } catch (IOException ignored) {} });
    }
    void leave() {
        session++;
        out = null;
        closeViewer();
        Socket s = socket;
        if (s != null) new Thread(() -> { try { s.close(); } catch (IOException ignored) {} }).start();
        home();
    }
    @Override public void onPictureInPictureModeChanged(boolean pip, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(pip, c);
        if (bar != null) bar.setVisibility(pip ? View.GONE : View.VISIBLE);
    }
    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        session++;
        closeViewer();
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        super.onDestroy();
    }
}
