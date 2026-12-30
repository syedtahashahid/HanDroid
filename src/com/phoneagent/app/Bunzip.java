package com.phoneagent.app;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

/** Unpacks bzip2, which Android cannot do itself. Damage is found by the caller, which checks the SHA-256 of every file. */
final class Bunzip extends InputStream {
    private static final int GROUP = 50, MAX_BITS = 20;

    private final InputStream in;
    private final byte[] raw = new byte[1 << 16];
    private int rawPos, rawLen;
    private long bits;
    private int bitCount;

    /** The current block: the low 8 bits are the byte, the rest points to the next one. */
    private int[] chain = new int[0];
    private int left, at, run, last = -1, repeat;
    private boolean ended;

    Bunzip(InputStream in) throws IOException {
        this.in = in;
        if (!header()) throw new IOException("Not a bzip2 file");
    }

    private int next() throws IOException {
        if (rawPos == rawLen) {
            rawLen = in.read(raw, 0, raw.length);
            rawPos = 0;
            if (rawLen <= 0) { rawLen = 0; return -1; }
        }
        return raw[rawPos++] & 255;
    }

    private int bits(int n) throws IOException {
        while (bitCount < n) {
            int b = next();
            if (b < 0) throw new EOFException("The archive ends too early");
            bits = bits << 8 | b;
            bitCount += 8;
        }
        bitCount -= n;
        return (int) (bits >>> bitCount & (1L << n) - 1);
    }

    /** Large archives are often several bzip2 streams after each other. */
    private boolean header() throws IOException {
        bitCount -= bitCount % 8;
        int b = bitCount >= 8 ? bits(8) : next();
        if (b < 0) return false;
        if (b != 'B' || bits(8) != 'Z' || bits(8) != 'h') return false;
        int level = bits(8) - '0';
        if (level < 1 || level > 9) return false;
        if (chain.length < level * 100000) chain = new int[level * 100000];
        return true;
    }

    /** Reads the next block; false at the end of the file. */
    private boolean block() throws IOException {
        while (true) {
            int a = bits(24), b = bits(24);
            bits(32); // Checksum
            if (a == 0x314159 && b == 0x265359) break;
            if (a != 0x177245 || b != 0x385090) throw new IOException("The archive is damaged");
            if (!header()) return false;
        }
        if (bits(1) != 0) throw new IOException("Old bzip2 files are not supported");
        int origin = bits(24);

        int[] order = new int[256];
        int used = 0, map = bits(16);
        for (int i = 0; i < 16; i++) if ((map >> 15 - i & 1) != 0) {
            int m = bits(16);
            for (int j = 0; j < 16; j++) if ((m >> 15 - j & 1) != 0) order[used++] = i * 16 + j;
        }
        int symbols = used + 2, tables = bits(3), selectors = bits(15);
        if (used == 0 || tables < 2 || tables > 6 || selectors == 0) throw new IOException("The archive is damaged");
        int[] mtf = {0, 1, 2, 3, 4, 5};
        byte[] selector = new byte[selectors];
        for (int i = 0; i < selectors; i++) {
            int j = 0;
            while (bits(1) == 1) if (++j >= tables) throw new IOException("The archive is damaged");
            int v = mtf[j];
            System.arraycopy(mtf, 0, mtf, 1, j);
            mtf[0] = v;
            selector[i] = (byte) v;
        }

        // For each table: the largest code of every length, what to subtract from a code, and the symbols in order.
        int[][] largest = new int[tables][MAX_BITS + 2], base = new int[tables][MAX_BITS + 2], symbol = new int[tables][symbols];
        for (int t = 0; t < tables; t++) {
            int[] length = new int[symbols];
            int n = bits(5);
            for (int i = 0; i < symbols; i++) {
                while (bits(1) == 1) n += bits(1) == 0 ? 1 : -1;
                if (n < 1 || n > MAX_BITS) throw new IOException("The archive is damaged");
                length[i] = n;
            }
            int code = 0, index = 0;
            for (int l = 1; l <= MAX_BITS; l++) {
                base[t][l] = code - index;
                for (int i = 0; i < symbols; i++) if (length[i] == l) { symbol[t][index++] = i; code++; }
                largest[t][l] = code - 1;
                code <<= 1;
            }
        }

        int[] count = new int[257];
        int n = 0, group = 0, inGroup = 0, runLength = 0, runBit = 1;
        int[] big = null, off = null, sym = null;
        while (true) {
            if (inGroup-- == 0) {
                if (group >= selectors) throw new IOException("The archive is damaged");
                int t = selector[group++];
                big = largest[t];
                off = base[t];
                sym = symbol[t];
                inGroup = GROUP - 1;
            }
            int l = 1, code = bits(1);
            while (code > big[l]) {
                if (++l > MAX_BITS) throw new IOException("The archive is damaged");
                code = code << 1 | bits(1);
            }
            int s = sym[code - off[l]];
            if (s < 2) {
                runLength += runBit << s;
                runBit <<= 1;
                if (runLength > chain.length) throw new IOException("The archive is damaged");
                continue;
            }
            if (runLength > 0) {
                if (n + runLength > chain.length) throw new IOException("The archive is damaged");
                int v = order[0];
                count[v + 1] += runLength;
                while (runLength-- > 0) chain[n++] = v;
                runLength = 0;
                runBit = 1;
            }
            if (s == symbols - 1) break;
            int v = order[s - 1];
            System.arraycopy(order, 0, order, 1, s - 1);
            order[0] = v;
            if (n >= chain.length) throw new IOException("The archive is damaged");
            count[v + 1]++;
            chain[n++] = v;
        }
        if (origin >= n) throw new IOException("The archive is damaged");
        for (int i = 1; i < 257; i++) count[i] += count[i - 1];
        for (int i = 0; i < n; i++) chain[count[chain[i] & 255]++] |= i << 8;
        at = chain[origin] >>> 8;
        left = n;
        run = 0;
        last = -1;
        return true;
    }

    @Override public int read(byte[] b, int off, int len) throws IOException {
        int done = 0;
        while (done < len) {
            if (repeat > 0) { b[off + done++] = (byte) last; repeat--; continue; }
            if (left == 0) {
                if (ended || !block()) { ended = true; break; }
                continue;
            }
            int e = chain[at], v = e & 255;
            at = e >>> 8;
            left--;
            // After four equal bytes comes the number of further ones.
            if (run == 4) { repeat = v; run = 0; continue; }
            run = v == last ? run + 1 : 1;
            last = v;
            b[off + done++] = (byte) v;
        }
        return done == 0 && len > 0 ? -1 : done;
    }

    @Override public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
    }

    @Override public void close() throws IOException { in.close(); }
}
