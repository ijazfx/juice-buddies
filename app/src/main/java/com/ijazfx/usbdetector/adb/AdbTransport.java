package com.ijazfx.usbdetector.adb;

import java.io.Closeable;
import java.io.IOException;

/** Byte pipe carrying ADB packets. {@link #close()} must unblock a pending read. */
public interface AdbTransport extends Closeable {
    void readFully(byte[] buffer, int length) throws IOException;

    /** Sends one USB transfer. */
    void write(byte[] data) throws IOException;

    @Override
    void close();
}
