package com.ijazfx.usbdetector.usb;

import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbRequest;

import com.ijazfx.usbdetector.adb.AdbTransport;

import java.io.IOException;
import java.nio.ByteBuffer;

/** ADB over a USB interface of class 0xFF / subclass 0x42 / protocol 0x01. */
public final class UsbAdbTransport implements AdbTransport {
    private static final int CHUNK = 16 * 1024; // per-transfer limit before Android 9
    private static final int WRITE_TIMEOUT_MS = 5000;

    private final UsbDeviceConnection connection;
    private final UsbInterface usbInterface;
    private final UsbEndpoint out;
    private final UsbRequest readRequest = new UsbRequest();
    private final ByteBuffer readBuffer = ByteBuffer.allocateDirect(CHUNK);
    private final Object readLock = new Object();
    private volatile boolean closed;

    private UsbAdbTransport(UsbDeviceConnection connection, UsbInterface usbInterface,
                            UsbEndpoint in, UsbEndpoint out) throws IOException {
        this.connection = connection;
        this.usbInterface = usbInterface;
        this.out = out;
        if (!readRequest.initialize(connection, in)) throw new IOException("Cannot read from USB device");
    }

    public static UsbInterface findAdbInterface(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface candidate = device.getInterface(i);
            if (candidate.getInterfaceClass() == UsbConstants.USB_CLASS_VENDOR_SPEC
                    && candidate.getInterfaceSubclass() == 0x42
                    && candidate.getInterfaceProtocol() == 0x01) {
                return candidate;
            }
        }
        return null;
    }

    public static UsbAdbTransport open(UsbManager manager, UsbDevice device) throws IOException {
        UsbInterface adb = findAdbInterface(device);
        if (adb == null) throw new IOException("USB debugging is off on that device");
        UsbEndpoint in = null;
        UsbEndpoint out = null;
        for (int i = 0; i < adb.getEndpointCount(); i++) {
            UsbEndpoint endpoint = adb.getEndpoint(i);
            if (endpoint.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
            if (endpoint.getDirection() == UsbConstants.USB_DIR_IN) in = endpoint;
            else out = endpoint;
        }
        if (in == null || out == null) throw new IOException("Unexpected ADB endpoints");
        UsbDeviceConnection connection = manager.openDevice(device);
        if (connection == null) throw new IOException("Cannot open USB device");
        try {
            if (!connection.claimInterface(adb, true)) throw new IOException("ADB interface is in use");
            return new UsbAdbTransport(connection, adb, in, out);
        } catch (IOException e) {
            connection.close();
            throw e;
        }
    }

    @Override
    public void readFully(byte[] buffer, int length) throws IOException {
        synchronized (readLock) {
            int offset = 0;
            while (offset < length) {
                readBuffer.clear();
                readBuffer.limit(Math.min(CHUNK, length - offset));
                // The close() flag is re-checked after queueing so a cancel can't slip in between.
                if (closed || !readRequest.queue(readBuffer)) throw new IOException("USB device gone");
                if (closed) readRequest.cancel();
                if (connection.requestWait() != readRequest || closed) throw new IOException("USB device gone");
                int count = readBuffer.position();
                readBuffer.flip();
                readBuffer.get(buffer, offset, count);
                offset += count;
            }
        }
    }

    @Override
    public void write(byte[] data) throws IOException {
        int offset = 0;
        while (offset < data.length) {
            int sent = closed ? -1
                    : connection.bulkTransfer(out, data, offset, Math.min(CHUNK, data.length - offset), WRITE_TIMEOUT_MS);
            if (sent <= 0) throw new IOException("USB write failed");
            offset += sent;
        }
        // Packet-aligned transfers need a zero-length packet so the device sees the end.
        if (data.length > 0 && data.length % out.getMaxPacketSize() == 0) {
            connection.bulkTransfer(out, new byte[1], 0, 0, WRITE_TIMEOUT_MS);
        }
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        readRequest.cancel(); // unblocks requestWait()
        synchronized (readLock) {
            readRequest.close();
        }
        connection.releaseInterface(usbInterface);
        connection.close();
    }
}
