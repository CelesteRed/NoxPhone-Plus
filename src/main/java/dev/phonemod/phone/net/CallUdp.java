package dev.phonemod.phone.net;

import com.google.gson.JsonObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Call voice and video to and from the relay over UDP. Opened when the relay offers it; if the relay never
 * answers (old relay, or the host blocks UDP) everything stays on the normal connection.
 */
final class CallUdp {
    private final DatagramSocket socket;
    private final InetSocketAddress relay;
    private final long token;
    private volatile boolean ready, closed;
    private volatile long lastHeard;
    private final AtomicInteger ids = new AtomicInteger();
    private final UdpWire.Assembler assembler = new UdpWire.Assembler();
    private final RelayClient.MediaSink sink;

    CallUdp(InetAddress host, int port, long token, RelayClient.MediaSink sink) throws Exception {
        this.relay = new InetSocketAddress(host, port);
        this.token = token;
        this.sink = sink;
        socket = new DatagramSocket();
        try {
            socket.connect(relay);
        } catch (Exception e) {
            socket.close();
            throw e;
        }
        Thread r = new Thread(this::receive, "phone-udp");
        r.setDaemon(true);
        r.start();
        Thread k = new Thread(this::keepAlive, "phone-udp-ping");
        k.setDaemon(true);
        k.start();
    }

    boolean ready() { return ready && !closed; }

    void close() {
        closed = true;
        ready = false;
        socket.close();
    }

    private boolean raw(byte[] b) {
        try {
            socket.send(new DatagramPacket(b, b.length, relay));
            return true;
        } catch (Exception ignored) {
            ready = false;
            return false;
        }
    }

    /** hello until the relay answers, then a ping every few seconds so routers keep the way open */
    private void keepAlive() {
        int tries = 0;
        while (!closed) {
            raw(UdpWire.control(ready ? UdpWire.PING : UdpWire.HELLO, token));
            long wait = ready || tries >= 12 ? 4000 : 500;
            try { Thread.sleep(wait); } catch (InterruptedException e) { return; }
            if (!ready && ++tries == 12) System.out.println("[phone] relay UDP didn't answer, calls use the normal connection");
            // nothing back for a while: fall back until it answers again
            if (ready && System.nanoTime() - lastHeard > 13_000_000_000L) { ready = false; tries = 0; }
        }
    }

    private void receive() {
        byte[] buf = new byte[2048];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        while (!closed) {
            try {
                p.setLength(buf.length);
                socket.receive(p);
                int len = p.getLength();
                int kind = UdpWire.kind(buf, len);
                if (kind < 0 || UdpWire.token(buf) != token) continue;
                lastHeard = System.nanoTime();
                if (kind == UdpWire.HELLO || kind == UdpWire.PING) {
                    if (!ready) System.out.println("[phone] call audio/video over UDP");
                    ready = true;
                    continue;
                }
                if (kind != UdpWire.CHUNK) continue;
                byte[] m = assembler.add(this, buf, len);
                if (m == null) continue;
                UdpWire.Message msg = UdpWire.decode(m);
                if (msg == null) continue;
                Frames.Frame frame = new Frames.Frame(msg.json(), msg.data());
                if (!closed && ("a".equals(frame.type()) || "v".equals(frame.type()))) sink.accept(frame);
            } catch (Exception e) {
                if (closed) return;
            }
        }
    }

    /** @return false if it couldn't go this way */
    boolean send(JsonObject json, byte[] data) {
        if (!ready() || data == null || data.length > UdpWire.MAX_MESSAGE) return false;
        byte[] m = UdpWire.encode(json, data);
        if (m.length > UdpWire.MAX_MESSAGE) return false;
        for (byte[] pkt : UdpWire.chunks(token, ids.incrementAndGet(), m)) if (!raw(pkt)) return false;
        return true;
    }
}
