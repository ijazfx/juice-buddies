package com.ijazfx.usbdetector.adb;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Host side of the ADB protocol: handshake, then multiplexed one-shot services. */
public final class AdbConnection implements Closeable {
    private static final int VERSION = 0x01000000;
    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_RSA_PUBLIC_KEY = 3;
    private static final byte[] EMPTY = new byte[0];
    private static final byte[] END = new byte[0];

    private final AdbTransport transport;
    private final Map<Integer, BlockingQueue<byte[]>> streams = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private volatile boolean closed;

    private AdbConnection(AdbTransport transport) {
        this.transport = transport;
    }

    /**
     * Blocks until the device accepts us. If the key is unknown the device shows its
     * "Allow USB debugging?" dialog and {@code onApprovalNeeded} runs.
     * Close the transport from another thread to cancel.
     */
    public static AdbConnection connect(AdbTransport transport, AdbKey key, Runnable onApprovalNeeded)
            throws IOException, GeneralSecurityException {
        AdbConnection connection = new AdbConnection(transport);
        connection.send(AdbMessage.CNXN, VERSION, AdbMessage.MAX_PAYLOAD, cString("host::"));
        boolean signed = false;
        boolean keySent = false;
        while (true) {
            AdbMessage message = AdbMessage.readFrom(transport);
            if (message.command == AdbMessage.CNXN) break;
            if (message.command != AdbMessage.AUTH || message.arg0 != AUTH_TOKEN) continue; // stale traffic
            if (!signed) {
                signed = true;
                connection.send(AdbMessage.AUTH, AUTH_SIGNATURE, 0, key.sign(message.payload));
            } else if (!keySent) {
                keySent = true;
                connection.send(AdbMessage.AUTH, AUTH_RSA_PUBLIC_KEY, 0, key.publicKeyPayload("usb-detector"));
                onApprovalNeeded.run();
            }
        }
        Thread reader = new Thread(connection::readLoop, "adb-reader");
        reader.setDaemon(true);
        reader.start();
        return connection;
    }

    /** Runs a shell command and returns its output as text. */
    public String shell(String command) throws IOException {
        return new String(run("shell:" + command), StandardCharsets.UTF_8).replace("\r", "");
    }

    /** Runs a command without any newline translation, for binary output. */
    public byte[] exec(String command) throws IOException {
        return run("exec:" + command);
    }

    private byte[] run(String service) throws IOException {
        int id = nextId.getAndIncrement();
        BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        streams.put(id, queue);
        try {
            if (closed) throw new IOException("Device disconnected");
            send(AdbMessage.OPEN, id, 0, cString(service));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            while (true) {
                byte[] chunk = queue.poll(20, TimeUnit.SECONDS);
                if (chunk == null) throw new IOException("Device did not respond");
                if (chunk == END) {
                    if (closed) throw new IOException("Device disconnected");
                    return output.toByteArray();
                }
                output.write(chunk);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            streams.remove(id);
        }
    }

    private void readLoop() {
        try {
            while (!closed) {
                AdbMessage message = AdbMessage.readFrom(transport);
                int remoteId = message.arg0;
                int localId = message.arg1;
                BlockingQueue<byte[]> queue = streams.get(localId);
                if (message.command == AdbMessage.WRTE) {
                    if (queue == null) {
                        send(AdbMessage.CLSE, localId, remoteId, EMPTY); // abandoned stream
                    } else {
                        queue.add(message.payload);
                        send(AdbMessage.OKAY, localId, remoteId, EMPTY);
                    }
                } else if (message.command == AdbMessage.CLSE && queue != null) {
                    // Acknowledge before waking the caller, so its next OPEN can't overtake this.
                    // remoteId 0 means the open was refused, so there is nothing to close.
                    if (remoteId != 0) send(AdbMessage.CLSE, localId, remoteId, EMPTY);
                    queue.add(END);
                }
            }
        } catch (IOException e) {
            close();
        }
    }

    private void send(int command, int arg0, int arg1, byte[] payload) throws IOException {
        synchronized (transport) {
            new AdbMessage(command, arg0, arg1, payload).writeTo(transport);
        }
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        closed = true;
        transport.close();
        for (BlockingQueue<byte[]> queue : streams.values()) queue.add(END);
    }

    private static byte[] cString(String text) {
        return (text + "\0").getBytes(StandardCharsets.UTF_8);
    }
}
