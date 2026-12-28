package app.pcv;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.security.keystore.*;
import android.util.DisplayMetrics;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.security.*;
import java.security.cert.Certificate;
import javax.net.ssl.*;
import org.webrtc.*;
import android.net.wifi.WifiManager;

public class HostService extends Service {
    static volatile String code, status, pending;
    static volatile Boolean answer;
    static volatile boolean running, control;
    ScreenCapturerAndroid capturer; SurfaceTextureHelper helper; VideoSource source; Rtc rtc;
    WifiManager.WifiLock wifi; PowerManager.WakeLock wake;
    ServerSocket server;
    DatagramSocket udp;
    volatile Socket client;

    @Override public IBinder onBind(Intent i) { return null; }

    static String fingerprint(Certificate c) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(c.getEncoded());
        return String.format("%02X%02X-%02X%02X-%02X%02X", h[0], h[1], h[2], h[3], h[4], h[5]);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || "stop".equals(i.getAction()) || running) {
            if (i == null || "stop".equals(i.getAction())) stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("s", "Screen sharing", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, HostService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "s").setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Screen sharing session active").setContentText("Tap to open").setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "STOP", stop).build()).build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        running = true;
        control = i.getBooleanExtra("control", false);
        code = String.format("%06d", new SecureRandom().nextInt(1000000));
        status = "Waiting for the other device to connect...";
        pending = null;
        answer = null;
        rtc = new Rtc(this);
        source = Rtc.factory.createVideoSource(true);
        helper = SurfaceTextureHelper.create("capture", Rtc.egl.getEglBaseContext());
        capturer = new ScreenCapturerAndroid(i.getParcelableExtra("data"), new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        });
        capturer.initialize(helper, this, source.getCapturerObserver());
        int[] size = size();
        capturer.startCapture(size[0], size[1], 60);
        wifi = getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "pcv");
        wifi.acquire();
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pcv:share");
        wake.acquire(4 * 60 * 60 * 1000L);
        new Thread(this::discovery).start();
        new Thread(() -> serve()).start();
        return START_NOT_STICKY;
    }

    void discovery() {
        try (DatagramSocket s = new DatagramSocket(47800)) {
            udp = s;
            byte[] buf = new byte[64];
            while (running) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                s.receive(p);
                if (new String(buf, 0, p.getLength()).equals("PCV?" + code)) {
                    byte[] r = "PCV!".getBytes();
                    s.send(new DatagramPacket(r, r.length, p.getSocketAddress()));
                }
            }
        } catch (IOException ignored) {}
    }

    static SSLContext tls() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias("pcv")) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC", "AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder("pcv", KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512).build());
            g.generateKeyPair();
        }
        KeyManagerFactory k = KeyManagerFactory.getInstance("X509");
        k.init(ks, null);
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(k.getKeyManagers(), null, null);
        return c;
    }

    void serve() {
        try {
            server = tls().getServerSocketFactory().createServerSocket(47801);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            String print = fingerprint(ks.getCertificate("pcv"));
            int bad = 0;
            while (running && bad < 5) {
                Socket s = server.accept();
                DataInputStream in;
                try {
                    s.setTcpNoDelay(true);
                    s.setSoTimeout(10000);
                    in = new DataInputStream(s.getInputStream());
                    if (!in.readUTF().equals(code)) { bad++; s.close(); continue; }
                } catch (IOException e) { s.close(); continue; }
                client = s;
                answer = null;
                pending = s.getInetAddress().getHostAddress() + "\nSecurity ID: " + print;
                for (int n = 0; running && answer == null && n < 600; n++) Thread.sleep(100);
                pending = null;
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                boolean ok = Boolean.TRUE.equals(answer);
                out.writeBoolean(ok);
                out.writeBoolean(control);
                out.flush();
                if (!ok) { s.close(); continue; }
                s.setSoTimeout(0);
                status = "CONNECTED: your screen is being shared";
                VideoTrack track = Rtc.factory.createVideoTrack("screen", source);
                RtpSender rs = rtc.pc.addTrack(track);
                out.writeUTF(rtc.local(true));
                out.flush();
                rtc.remote(SessionDescription.Type.ANSWER, in.readUTF());
                RtpParameters p = rs.getParameters();
                p.degradationPreference = RtpParameters.DegradationPreference.BALANCED;
                for (RtpParameters.Encoding e : p.encodings) { e.maxBitrateBps = 6000000; e.maxFramerate = 60; }
                rs.setParameters(p);
                input(in);
                break;
            }
        } catch (Exception e) {
            status = "Session ended: " + e.getMessage();
        }
        stopSelf();
    }

    void input(DataInputStream in) {
        Handler main = new Handler(Looper.getMainLooper());
        try {
            while (running) {
                String cmd = in.readUTF();
                if (control) main.post(() -> {
                    ControlService c = ControlService.self;
                    if (running && c != null) try { c.handle(cmd); } catch (RuntimeException ignored) {}
                });
            }
        } catch (IOException e) { stopSelf(); }
    }

    int[] size() {
        DisplayMetrics m = new DisplayMetrics();
        getSystemService(DisplayManager.class).getDisplay(0).getRealMetrics(m);
        float k = Math.min(1f, 720f / Math.min(m.widthPixels, m.heightPixels));
        return new int[]{(int) (m.widthPixels * k) & ~1, (int) (m.heightPixels * k) & ~1};
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (capturer != null) { int[] s = size(); capturer.changeCaptureFormat(s[0], s[1], 60); }
    }

    @Override public void onDestroy() {
        running = false;
        pending = null;
        try { if (client != null) client.close(); } catch (IOException ignored) {}
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        if (udp != null) udp.close();
        ControlService c = ControlService.self;
        if (c != null) c.release();
        if (capturer != null) {
            try { capturer.stopCapture(); } catch (InterruptedException ignored) {}
            capturer.dispose(); capturer = null;
            rtc.pc.dispose(); source.dispose(); helper.dispose();
        }
        if (wifi != null && wifi.isHeld()) wifi.release();
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
