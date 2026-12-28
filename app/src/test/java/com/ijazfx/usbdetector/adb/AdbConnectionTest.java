package com.ijazfx.usbdetector.adb;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.math.BigInteger;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs the client against an in-memory adbd that verifies keys the way a phone does. */
public class AdbConnectionTest {
    private static final class Pipe implements AdbTransport {
        final DataInputStream in;
        final OutputStream out;

        Pipe(InputStream in, OutputStream out) {
            this.in = new DataInputStream(in);
            this.out = out;
        }

        @Override public void readFully(byte[] buffer, int length) throws IOException { in.readFully(buffer, 0, length); }
        @Override public void write(byte[] data) throws IOException { out.write(data); out.flush(); }
        @Override public void close() {
            try { in.close(); out.close(); } catch (IOException ignored) { }
        }
    }

    private static final byte[] BIG = new byte[150_000];
    static { new Random(1).nextBytes(BIG); }

    private final List<String> services = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, byte[]> replies = new HashMap<>();
    private volatile RSAPublicKey trusted;

    private AdbConnection connect(AdbKey key, Runnable approval) throws Exception {
        PipedInputStream a = new PipedInputStream(1 << 20);
        PipedInputStream b = new PipedInputStream(1 << 20);
        Pipe host = new Pipe(a, new PipedOutputStream(b));
        Pipe device = new Pipe(b, new PipedOutputStream(a));
        Thread thread = new Thread(() -> adbd(device));
        thread.setDaemon(true);
        thread.start();
        return AdbConnection.connect(host, key, approval);
    }

    private void adbd(Pipe device) {
        try {
            assertEquals(AdbMessage.CNXN, AdbMessage.readFrom(device).command);
            byte[] token = new byte[20];
            while (true) {
                new Random().nextBytes(token);
                new AdbMessage(AdbMessage.AUTH, 1, 0, token).writeTo(device);
                AdbMessage reply = AdbMessage.readFrom(device);
                if (reply.arg0 == 2 && trusted != null && verify(token, reply.payload)) break;
                if (reply.arg0 == 3) { trusted = parseKey(reply.payload); break; }
            }
            new AdbMessage(AdbMessage.CNXN, 0x01000001, 1 << 20, "device::".getBytes()).writeTo(device);
            int remoteId = 100;
            while (true) {
                AdbMessage open = AdbMessage.readFrom(device);
                if (open.command != AdbMessage.OPEN) continue;
                String service = new String(open.payload, 0, open.payload.length - 1, StandardCharsets.UTF_8);
                services.add(service);
                byte[] reply = replies.get(service);
                if ("shell:unplug".equals(service)) { device.close(); return; }
                if ("shell:refuse".equals(service)) {
                    new AdbMessage(AdbMessage.CLSE, 0, open.arg0, new byte[0]).writeTo(device);
                    continue;
                }
                int id = ++remoteId;
                new AdbMessage(AdbMessage.OKAY, id, open.arg0, new byte[0]).writeTo(device);
                for (int at = 0; reply != null && at < reply.length; at += 65536) {
                    new AdbMessage(AdbMessage.WRTE, id, open.arg0,
                            Arrays.copyOfRange(reply, at, Math.min(reply.length, at + 65536))).writeTo(device);
                    AdbMessage ack = AdbMessage.readFrom(device);
                    assertEquals(AdbMessage.OKAY, ack.command);
                    assertEquals(id, ack.arg1);
                }
                new AdbMessage(AdbMessage.CLSE, id, open.arg0, new byte[0]).writeTo(device);
            }
        } catch (Exception closed) {
            device.close();
        }
    }

    private boolean verify(byte[] token, byte[] signature) throws Exception {
        byte[] prefix = {0x30, 0x21, 0x30, 9, 6, 5, 0x2b, 0x0e, 3, 2, 0x1a, 5, 0, 4, 0x14};
        Signature verifier = Signature.getInstance("NONEwithRSA");
        verifier.initVerify(trusted);
        verifier.update(prefix);
        verifier.update(token);
        return verifier.verify(signature);
    }

    /** Decodes the struct and checks the Montgomery constants adbd's verifier depends on. */
    private static RSAPublicKey parseKey(byte[] payload) throws Exception {
        assertEquals(0, payload[payload.length - 1]);
        String text = new String(payload, 0, payload.length - 1, StandardCharsets.UTF_8);
        ByteBuffer struct = ByteBuffer.wrap(Base64.getDecoder().decode(text.split(" ")[0])).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(524, struct.capacity());
        assertEquals(64, struct.getInt());
        int n0inv = struct.getInt();
        BigInteger n = readLittle(struct);
        assertEquals(-1, n0inv * n.intValue());
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(n), readLittle(struct));
        return (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(n, BigInteger.valueOf(struct.getInt())));
    }

    private static BigInteger readLittle(ByteBuffer from) {
        byte[] big = new byte[256];
        for (int i = 255; i >= 0; i--) big[i] = from.get();
        return new BigInteger(1, big);
    }

    @Test(timeout = 20000)
    public void asksForApprovalOnceThenTrustsStoredKey() throws Exception {
        File file = File.createTempFile("adb", "key");
        assertTrue(file.delete());
        AtomicBoolean asked = new AtomicBoolean();
        connect(AdbKey.loadOrCreate(file), () -> asked.set(true)).close();
        assertTrue(asked.get());
        asked.set(false);
        connect(AdbKey.loadOrCreate(file), () -> asked.set(true)).close();
        assertFalse(asked.get());
    }

    @Test(timeout = 20000)
    public void listsAppsWithRunningState() throws Exception {
        replies.put("shell:pm list packages -3", "package:com.a\r\npackage:com.b\r\n".getBytes());
        replies.put("shell:pm list packages -s", "package:com.sys\n".getBytes());
        replies.put("shell:ps -A -o NAME 2>/dev/null || ps", "NAME\ninit\ncom.b:push\ncom.sys\n".getBytes());
        replies.put("shell:dumpsys activity activities | grep ResumedActivity",
                "  mResumedActivity: ActivityRecord{1f2 u0 com.b/.Main t12}\n".getBytes());
        List<RemoteDevice.InstalledApp> apps = new RemoteDevice(connect(AdbKey.generate(), () -> { })).listApps();
        assertEquals(3, apps.size());
        assertEquals("com.b", apps.get(0).packageName);
        assertTrue(apps.get(0).running && apps.get(0).foreground && !apps.get(0).system);
        assertTrue(apps.get(1).system);
        assertFalse(apps.get(2).running);
    }

    @Test(timeout = 20000)
    public void transfersLargeBinaryIntact() throws Exception {
        replies.put("exec:screencap -p", BIG);
        assertArrayEquals(BIG, new RemoteDevice(connect(AdbKey.generate(), () -> { })).screenshotPng());
    }

    @Test(timeout = 20000)
    public void sendsControlCommands() throws Exception {
        RemoteDevice remote = new RemoteDevice(connect(AdbKey.generate(), () -> { }));
        remote.launch("com.a");
        remote.forceStop("com.a");
        remote.tap(10, 20);
        remote.type("it's $HOME; ok");
        assertEquals(Arrays.asList(
                "shell:monkey -p com.a -c android.intent.category.LAUNCHER 1 2>&1",
                "shell:am force-stop com.a 2>&1",
                "shell:input tap 10 20 2>&1",
                "shell:input text 'it'\\''s%s$HOME;%sok' 2>&1"), services);
        assertThrows(IllegalArgumentException.class, () -> remote.forceStop("com.a; reboot"));
    }

    @Test(timeout = 20000)
    public void surfacesVendorInputBlock() throws Exception {
        replies.put("shell:input tap 1 1 2>&1",
                "java.lang.SecurityException: requires INJECT_EVENTS permission".getBytes());
        RemoteDevice remote = new RemoteDevice(connect(AdbKey.generate(), () -> { }));
        assertTrue(assertThrows(IOException.class, () -> remote.tap(1, 1)).getMessage().contains("Security settings"));
    }

    @Test(timeout = 20000)
    public void unplugFailsPendingCommandImmediately() throws Exception {
        AdbConnection adb = connect(AdbKey.generate(), () -> { });
        assertEquals("", adb.shell("refuse"));
        assertThrows(IOException.class, () -> adb.shell("unplug"));
        assertTrue(adb.isClosed());
    }
}
