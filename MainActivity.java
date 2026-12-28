package app.pcv;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.graphics.Typeface;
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
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(dp(24), dp(28), dp(24), dp(24));
        GradientDrawable background = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[]{0xFF080D1B, 0xFF101C3D, 0xFF09152B});
        l.setBackground(background);
        l.setAlpha(0);
        l.animate().alpha(1).setDuration(300);
        setContentView(l);
        return l;
    }
    int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable shape(int color, int border, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(dp(1), border);
        return d;
    }

    TextView title(LinearLayout l, String value, int size) {
        TextView t = text(l, value, size);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setLetterSpacing(-0.02f);
        return t;
    }

    TextView caption(LinearLayout l, String value) {
        TextView t = text(l, value, 14);
        t.setTextColor(0xFFB8C5E2);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    void brandHeader(LinearLayout l, String heading, String subtitle) {
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.brand_mark);
        mark.setContentDescription("Phone Control and View logo");
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(dp(96), dp(96));
        imageParams.bottomMargin = dp(12);
        l.addView(mark, imageParams);
        title(l, heading, 30);
        TextView sub = caption(l, subtitle);
        sub.setPadding(dp(12), dp(4), dp(12), dp(16));
    }

    LinearLayout panel(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        card.setBackground(shape(0xCC121E3A, 0x443F72D8, 22));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        params.bottomMargin = dp(12);
        parent.addView(card, params);
        return card;
    }

    TextView text(LinearLayout l, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setPadding(0, dp(10), 0, dp(10));
        l.addView(t);
        return t;
    }

    Button action(LinearLayout l, String s, Runnable r, boolean primary, boolean danger) {
        Button x = new Button(this);
        x.setText(s);
        x.setAllCaps(false);
        x.setTextSize(15);
        x.setTextColor(danger ? 0xFFFFCFD4 : Color.WHITE);
        x.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        x.setGravity(Gravity.CENTER);
        x.setMinHeight(dp(56));
        x.setMinimumHeight(dp(56));
        x.setPadding(dp(18), 0, dp(18), 0);
        if (primary) {
            GradientDrawable fill = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF176BFF, 0xFF08AEEA});
            fill.setCornerRadius(dp(18));
            x.setBackground(fill);
            x.setElevation(dp(4));
        } else {
            x.setBackground(shape(danger ? 0x332D1523 : 0x331A2B50,
                danger ? 0xAAFF6577 : 0x665994E8, 18));
        }
        x.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(56));
        params.topMargin = dp(6);
        params.bottomMargin = dp(6);
        l.addView(x, params);
        return x;
    }

    Button button(LinearLayout l, String s, Runnable r) {
        return action(l, s, r, true, false);
    }

    Button outlineButton(LinearLayout l, String s, Runnable r) {
        return action(l, s, r, false, false);
    }

    Button dangerButton(LinearLayout l, String s, Runnable r) {
        return action(l, s, r, false, true);
    }

    void home() {
        LinearLayout l = page("home");
        brandHeader(l, "Phone Control", "VIEW  ·  CONNECT  ·  CONTROL");
        LinearLayout steps = panel(l);
        TextView overline = text(steps, "YOUR DEVICES, TOGETHER", 12);
        overline.setTextColor(0xFF70D9FF);
        overline.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text(steps, "A private connection over your local Wi-Fi.", 16);
        caption(steps, "Both phones need to be on the same network.");
        button(l, "Share this phone", this::pick);
        outlineButton(l, "Connect to a phone", this::join);
        TextView privacy = caption(l, "You approve every connection. Never share a code with someone you don't trust.");
        privacy.setTextSize(12);
        privacy.setPadding(dp(12), dp(12), dp(12), 0);
    }
    void pick() {
        LinearLayout l = page("pick");
        title(l, "Choose a share mode", 26);
        caption(l, "Choose what the other phone can do.");
        LinearLayout modes = panel(l);
        TextView viewTitle = title(modes, "View only", 19);
        viewTitle.setTextColor(0xFF72D8FF);
        caption(modes, "Share your screen without allowing remote input.");
        button(modes, "Start view-only session", () -> capture(false));
        TextView controlTitle = title(modes, "Remote control", 19);
        controlTitle.setPadding(0, dp(12), 0, dp(4));
        caption(modes, "Let the other phone see and control this screen.");
        outlineButton(modes, "Start control session", () -> {
            if (ControlService.self != null) capture(true);
            else {
                Toast.makeText(this, "Turn on the Phone Control and View accessibility service, then try again", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        outlineButton(l, "Back", this::home);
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
        brandHeader(l, HostService.control ? "Control session" : "View-only session", "READY TO CONNECT");
        LinearLayout card = panel(l);
        TextView label = text(card, "SHARE THIS SIX-DIGIT CODE", 12);
        label.setTextColor(0xFF70D9FF);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView code = title(card, HostService.code, 44);
        code.setLetterSpacing(0.14f);
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF4DCBFF));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        progressParams.topMargin = dp(8);
        card.addView(progress, progressParams);
        info = caption(card, HostService.status);
        text(card, "Compare the Security ID on both phones before allowing access.", 13);
        dangerButton(l, "Stop sharing", () -> { stopService(new Intent(this, HostService.class)); home(); });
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
        brandHeader(l, "Connect to a phone", "ENTER THE CODE FROM THE HOST PHONE");
        LinearLayout card = panel(l);
        EditText e = new EditText(this);
        e.setHint("· · ·  · · ·");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF6D7D9D);
        e.setGravity(Gravity.CENTER);
        e.setTextSize(30);
        e.setLetterSpacing(0.12f);
        e.setBackground(shape(0xFF0A142A, 0x665994E8, 16));
        e.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.addView(e, new LinearLayout.LayoutParams(-1, dp(68)));
        caption(card, "The host must approve before the screen is shared.");
        button(l, "Find phone", () -> {
            String c = e.getText().toString();
            if (c.length() == 6) connect(c);
            else {
                e.setError("Enter the full 6-digit code");
                e.requestFocus();
            }
        });
        outlineButton(l, "Back", this::home);
    }

    void connect(String code) {
        LinearLayout l = page("connecting");
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFF4DCBFF));
        l.addView(progress, new LinearLayout.LayoutParams(dp(44), dp(44)));
        title(l, "Finding your phone", 24);
        TextView t = caption(l, "Searching your local network…");
        final int my = ++session;
        outlineButton(l, "Cancel", this::leave);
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
        l.setPadding(dp(12), dp(12), dp(12), dp(12));
        startForegroundService(new Intent(this, KeepService.class));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stats = text(l, "Measuring connection…", 12);
        stats.setTextColor(0xFFB8C5E2);
        stats.setBackground(shape(0xCC121E3A, 0x443F72D8, 24));
        stats.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(-1, -2);
        statsParams.bottomMargin = dp(10);
        stats.setLayoutParams(statsParams);
        holder = new FrameLayout(this);
        holder.setBackground(shape(0xFF050A14, 0x553F72D8, 22));
        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(-1, 0, 1);
        holderParams.bottomMargin = dp(10);
        l.addView(holder, holderParams);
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
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.setBackground(shape(0xCC121E3A, 0x443F72D8, 22));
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
        small("×", this::leave);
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
        box.setBackground(shape(0xF20B1428, 0x665994E8, 20));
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
        Button b = new Button(this);
        b.setText(s);
        b.setContentDescription(s.equals("×") ? "Disconnect" : s);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setBackground(shape(0xFF1A2B50, 0x665994E8, 14));
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
        params.leftMargin = dp(4);
        params.rightMargin = dp(4);
        bar.addView(b, params);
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
