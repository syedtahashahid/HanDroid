package com.phoneagent.app;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Reads the plain files of a tar archive, one after the other. */
final class Untar {
    interface Sink {
        /** Where to write this file, or null to skip it. "name" has no folders. */
        OutputStream open(String name, long size) throws IOException;
    }

    private Untar() {}

    static void read(InputStream in, Sink sink) throws IOException {
        byte[] head = new byte[512], b = new byte[1 << 16];
        while (full(in, head)) {
            if (head[0] == 0) return;
            String name = text(head, 0, 100);
            long size = Long.parseLong(text(head, 124, 12).trim(), 8), pad = (512 - size % 512) % 512;
            boolean file = head[156] == '0' || head[156] == 0;
            try (OutputStream out = file ? sink.open(name.substring(name.lastIndexOf('/') + 1), size) : null) {
                for (long left = size; left > 0; ) {
                    int n = in.read(b, 0, (int) Math.min(b.length, left));
                    if (n < 0) throw new EOFException("The archive ends too early");
                    if (out != null) out.write(b, 0, n);
                    left -= n;
                }
            }
            for (int n; pad > 0; pad -= n) if ((n = in.read(b, 0, (int) pad)) < 0) throw new EOFException("The archive ends too early");
        }
    }

    private static boolean full(InputStream in, byte[] b) throws IOException {
        for (int n = 0, k; n < b.length; n += k) if ((k = in.read(b, n, b.length - n)) < 0) return false;
        return true;
    }

    private static String text(byte[] b, int from, int length) {
        int n = 0;
        while (n < length && b[from + n] != 0) n++;
        return new String(b, from, n, java.nio.charset.StandardCharsets.UTF_8);
    }
}
