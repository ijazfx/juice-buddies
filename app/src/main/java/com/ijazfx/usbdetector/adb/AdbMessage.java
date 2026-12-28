package com.ijazfx.usbdetector.adb;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** ADB wire packet: 24-byte little-endian header plus optional payload. */
public final class AdbMessage {
    public static final int CNXN = 0x4e584e43;
    public static final int AUTH = 0x48545541;
    public static final int OPEN = 0x4e45504f;
    public static final int OKAY = 0x59414b4f;
    public static final int CLSE = 0x45534c43;
    public static final int WRTE = 0x45545257;

    static final int HEADER_SIZE = 24;
    static final int MAX_PAYLOAD = 64 * 1024;

    public final int command;
    public final int arg0;
    public final int arg1;
    public final byte[] payload;

    public AdbMessage(int command, int arg0, int arg1, byte[] payload) {
        this.command = command;
        this.arg0 = arg0;
        this.arg1 = arg1;
        this.payload = payload;
    }

    public void writeTo(AdbTransport transport) throws IOException {
        int checksum = 0;
        for (byte b : payload) checksum += b & 0xff;
        transport.write(ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(command).putInt(arg0).putInt(arg1)
                .putInt(payload.length).putInt(checksum).putInt(~command).array());
        if (payload.length > 0) transport.write(payload);
    }

    public static AdbMessage readFrom(AdbTransport transport) throws IOException {
        byte[] raw = new byte[HEADER_SIZE];
        transport.readFully(raw, raw.length);
        ByteBuffer header = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int command = header.getInt();
        int arg0 = header.getInt();
        int arg1 = header.getInt();
        int length = header.getInt();
        header.getInt(); // checksum: USB already guarantees integrity, newer devices send 0
        if (header.getInt() != ~command) throw new IOException("Corrupt ADB packet");
        if (length < 0 || length > MAX_PAYLOAD) throw new IOException("Bad ADB payload size " + length);
        byte[] payload = new byte[length];
        if (length > 0) transport.readFully(payload, length);
        return new AdbMessage(command, arg0, arg1, payload);
    }
}
