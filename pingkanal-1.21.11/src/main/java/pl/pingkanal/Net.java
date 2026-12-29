package pl.pingkanal;

import net.minecraft.client.MinecraftClient;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;

/** Minimalny klient MQTT (QoS 0) - przesyla pingi przez publiczny broker. */
public class Net {
    static final String HOST = "broker.hivemq.com";
    volatile String code;
    volatile String status = "rozłączono";
    private volatile Socket socket;
    private final ScheduledExecutorService out = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pingkanal-out"); t.setDaemon(true); return t;
    });

    Net() { out.scheduleAtFixedRate(() -> write(0xC0, new byte[0]), 30, 30, TimeUnit.SECONDS); }

    void join(String c) {
        leave();
        code = c;
        Thread t = new Thread(() -> run(c), "pingkanal-in");
        t.setDaemon(true);
        t.start();
    }

    void leave() {
        code = null;
        status = "rozłączono";
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
    }

    void publish(String msg) {
        String c = code;
        out.execute(() -> write(0x30, join(str(topic(c)), msg.getBytes(StandardCharsets.UTF_8))));
    }

    private static String topic(String c) { return "pingkanal-mc/v1/" + c; }

    private void run(String c) {
        while (c.equals(code)) {
            try (Socket s = new Socket()) {
                status = "łączenie...";
                s.connect(new InetSocketAddress(HOST, 1883), 5000);
                if (!c.equals(code)) return;
                socket = s;
                String id = "pk" + UUID.randomUUID().toString().substring(0, 18);
                write(0x10, join(str("MQTT"), new byte[]{4, 2, 0, 60}, str(id)));
                write(0x82, join(new byte[]{0, 1}, str(topic(c)), new byte[]{0}));
                DataInputStream in = new DataInputStream(s.getInputStream());
                while (c.equals(code)) {
                    int type = in.readUnsignedByte();
                    int len = 0, shift = 0, b;
                    do { b = in.readUnsignedByte(); len |= (b & 127) << shift; shift += 7; } while ((b & 128) != 0 && shift < 28);
                    if (len > 4096) throw new IOException("za duzy pakiet");
                    byte[] body = in.readNBytes(len);
                    if (type >> 4 == 9) status = "połączono";
                    if (type >> 4 == 3 && len > 2) {
                        int skip = 2 + ((body[0] & 255) << 8 | body[1] & 255);
                        if (skip >= len) continue;
                        String msg = new String(body, skip, len - skip, StandardCharsets.UTF_8);
                        MinecraftClient.getInstance().execute(() -> { if (c.equals(code)) PingMod.receive(msg); });
                    }
                }
            } catch (IOException e) {
                if (!c.equals(code)) return;
                status = "błąd połączenia, ponawiam";
                try { Thread.sleep(3000); } catch (InterruptedException x) { return; }
            }
        }
    }

    private synchronized void write(int header, byte[] body) {
        Socket s = socket;
        if (s == null || s.isClosed()) return;
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(header);
            int n = body.length;
            do { int d = n % 128; n /= 128; b.write(n > 0 ? d | 128 : d); } while (n > 0);
            b.write(body);
            s.getOutputStream().write(b.toByteArray());
        } catch (IOException ignored) {}
    }

    private static byte[] str(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        return join(new byte[]{(byte) (b.length >> 8), (byte) b.length}, b);
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.writeBytes(p);
        return o.toByteArray();
    }
}
