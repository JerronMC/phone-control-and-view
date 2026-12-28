package app.pcv;
import android.content.Context;
import org.webrtc.*;
import java.util.*;
import java.util.concurrent.*;

class Rtc implements PeerConnection.Observer {
    static EglBase egl; static PeerConnectionFactory factory;
    final PeerConnection pc;
    private final CountDownLatch gathered = new CountDownLatch(1);
    volatile VideoSink sink;
    Rtc(Context c) {
        if (factory == null) {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(c.getApplicationContext()).createInitializationOptions());
            egl = EglBase.create();
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())).createPeerConnectionFactory();
        }
        pc = factory.createPeerConnection(new PeerConnection.RTCConfiguration(new ArrayList<>()), this);
    }
    static class Wait implements SdpObserver {
        final CountDownLatch l = new CountDownLatch(1); SessionDescription d; String error;
        public void onCreateSuccess(SessionDescription s) { d = s; l.countDown(); }
        public void onSetSuccess() { l.countDown(); }
        public void onCreateFailure(String e) { error = e; l.countDown(); }
        public void onSetFailure(String e) { error = e; l.countDown(); }
        Wait get() throws Exception {
            if (!l.await(10, TimeUnit.SECONDS) || error != null) throw new Exception("WebRTC setup failed " + error);
            return this;
        }
    }
    String local(boolean offer) throws Exception {
        Wait w = new Wait();
        if (offer) pc.createOffer(w, new MediaConstraints()); else pc.createAnswer(w, new MediaConstraints());
        SessionDescription d = w.get().d;
        Wait s = new Wait(); pc.setLocalDescription(s, d); s.get();
        gathered.await(5, TimeUnit.SECONDS);
        return pc.getLocalDescription().description;
    }
    void remote(SessionDescription.Type t, String sdp) throws Exception {
        Wait w = new Wait(); pc.setRemoteDescription(w, new SessionDescription(t, sdp)); w.get();
    }
    public void onIceGatheringChange(PeerConnection.IceGatheringState s) { if (s == PeerConnection.IceGatheringState.COMPLETE) gathered.countDown(); }
    public void onTrack(RtpTransceiver t) {
        if (sink != null && t.getReceiver().track() instanceof VideoTrack) ((VideoTrack) t.getReceiver().track()).addSink(sink);
    }
    public void onSignalingChange(PeerConnection.SignalingState s) {}
    public void onIceConnectionChange(PeerConnection.IceConnectionState s) {}
    public void onIceConnectionReceivingChange(boolean b) {}
    public void onIceCandidate(IceCandidate c) {}
    public void onIceCandidatesRemoved(IceCandidate[] c) {}
    public void onAddStream(MediaStream s) {}
    public void onRemoveStream(MediaStream s) {}
    public void onDataChannel(DataChannel d) {}
    public void onRenegotiationNeeded() {}
}
