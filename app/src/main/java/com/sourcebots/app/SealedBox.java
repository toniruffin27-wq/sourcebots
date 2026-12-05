package com.sourcebots.app;

import java.security.SecureRandom;

/**
 * libsodium crypto_box_seal in plain Java (X25519 + XSalsa20-Poly1305, nonce = BLAKE2b-192(epk||pk)).
 * GitHub requires repo secrets to be encrypted this way with the repo's public key before upload.
 * Ported from TweetNaCl (public domain). No Android classes, so it is unit-tested on a plain JVM.
 */
final class SealedBox {
    private SealedBox() {}

    static byte[] seal(byte[] msg, byte[] pk) { byte[] esk = new byte[32]; new SecureRandom().nextBytes(esk); return seal(msg, pk, esk); }

    static byte[] seal(byte[] msg, byte[] pk, byte[] esk) {
        if (pk == null || pk.length != 32) throw new IllegalArgumentException("public key must be 32 bytes");
        byte[] epk = new byte[32];
        scalarmultBase(epk, esk);
        byte[] in = new byte[64]; System.arraycopy(epk, 0, in, 0, 32); System.arraycopy(pk, 0, in, 32, 32);
        byte[] nonce = blake2b(in, 24);
        byte[] s = new byte[32]; scalarmult(s, esk, pk);
        byte[] k = new byte[32]; hsalsa20(k, new byte[16], s, SIGMA);
        // secretbox: XSalsa20 with subkey HSalsa20(k, nonce[0..16]), nonce[16..24]
        byte[] subkey = new byte[32]; byte[] n16 = new byte[16]; System.arraycopy(nonce, 0, n16, 0, 16);
        hsalsa20(subkey, n16, k, SIGMA);
        byte[] n8 = new byte[8]; System.arraycopy(nonce, 16, n8, 0, 8);
        byte[] stream = new byte[32 + msg.length];
        salsa20Stream(stream, n8, subkey);
        byte[] ct = new byte[msg.length];
        for (int i = 0; i < msg.length; i++) ct[i] = (byte) (msg[i] ^ stream[32 + i]);
        byte[] polyKey = new byte[32]; System.arraycopy(stream, 0, polyKey, 0, 32);
        byte[] tag = poly1305(ct, polyKey);
        byte[] out = new byte[32 + 16 + ct.length];
        System.arraycopy(epk, 0, out, 0, 32); System.arraycopy(tag, 0, out, 32, 16); System.arraycopy(ct, 0, out, 48, ct.length);
        return out;
    }

    // ---------- Salsa20 ----------
    private static final byte[] SIGMA = "expand 32-byte k".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static int ld(byte[] x, int o) { return (x[o] & 0xff) | (x[o + 1] & 0xff) << 8 | (x[o + 2] & 0xff) << 16 | (x[o + 3] & 0xff) << 24; }
    private static void st(byte[] x, int o, int u) { x[o] = (byte) u; x[o + 1] = (byte) (u >>> 8); x[o + 2] = (byte) (u >>> 16); x[o + 3] = (byte) (u >>> 24); }

    private static void core(byte[] out, byte[] in, byte[] k, byte[] c, boolean h) {
        int[] w = new int[16], x = new int[16], y = new int[16];
        for (int i = 0; i < 4; i++) { x[5 * i] = ld(c, 4 * i); x[1 + i] = ld(k, 4 * i); x[6 + i] = ld(in, 4 * i); x[11 + i] = ld(k, 16 + 4 * i); }
        System.arraycopy(x, 0, y, 0, 16);
        int[] t = new int[4];
        for (int i = 0; i < 20; i++) {
            for (int j = 0; j < 4; j++) {
                for (int m = 0; m < 4; m++) t[m] = x[(5 * j + 4 * m) % 16];
                t[1] ^= Integer.rotateLeft(t[0] + t[3], 7);
                t[2] ^= Integer.rotateLeft(t[1] + t[0], 9);
                t[3] ^= Integer.rotateLeft(t[2] + t[1], 13);
                t[0] ^= Integer.rotateLeft(t[3] + t[2], 18);
                for (int m = 0; m < 4; m++) w[4 * j + (j + m) % 4] = t[m];
            }
            System.arraycopy(w, 0, x, 0, 16);
        }
        if (h) {
            for (int i = 0; i < 16; i++) x[i] += y[i];
            for (int i = 0; i < 4; i++) { x[5 * i] -= ld(c, 4 * i); x[6 + i] -= ld(in, 4 * i); }
            for (int i = 0; i < 4; i++) { st(out, 4 * i, x[5 * i]); st(out, 16 + 4 * i, x[6 + i]); }
        } else for (int i = 0; i < 16; i++) st(out, 4 * i, x[i] + y[i]);
    }

    static void hsalsa20(byte[] out, byte[] in, byte[] k, byte[] c) { core(out, in, k, c, true); }

    private static void salsa20Stream(byte[] out, byte[] n8, byte[] k) {
        byte[] z = new byte[16], x = new byte[64];
        System.arraycopy(n8, 0, z, 0, 8);
        int pos = 0;
        while (pos < out.length) {
            core(x, z, k, SIGMA, false);
            int n = Math.min(64, out.length - pos);
            System.arraycopy(x, 0, out, pos, n);
            pos += n;
            int u = 1;
            for (int i = 8; i < 16; i++) { u += z[i] & 0xff; z[i] = (byte) u; u >>>= 8; }
        }
    }

    // ---------- Poly1305 (BigInteger: messages here are small) ----------
    private static byte[] poly1305(byte[] m, byte[] key) {
        java.math.BigInteger p = java.math.BigInteger.ONE.shiftLeft(130).subtract(java.math.BigInteger.valueOf(5));
        byte[] rb = new byte[16]; System.arraycopy(key, 0, rb, 0, 16);
        rb[3] &= 15; rb[7] &= 15; rb[11] &= 15; rb[15] &= 15; rb[4] &= (byte) 252; rb[8] &= (byte) 252; rb[12] &= (byte) 252;
        java.math.BigInteger r = le(rb, 0, 16), s = le(key, 16, 16), acc = java.math.BigInteger.ZERO;
        for (int i = 0; i < m.length; i += 16) {
            int n = Math.min(16, m.length - i);
            byte[] blk = new byte[n + 1]; System.arraycopy(m, i, blk, 0, n); blk[n] = 1;
            acc = acc.add(le(blk, 0, n + 1)).multiply(r).mod(p);
        }
        acc = acc.add(s);
        byte[] out = new byte[16]; byte[] be = acc.toByteArray();
        for (int i = 0; i < 16 && i < be.length; i++) out[i] = be[be.length - 1 - i];
        return out;
    }
    private static java.math.BigInteger le(byte[] b, int o, int n) { byte[] be = new byte[n + 1]; for (int i = 0; i < n; i++) be[n - i] = b[o + i]; return new java.math.BigInteger(be); }

    // ---------- X25519 (TweetNaCl field arithmetic) ----------
    private static final long[] _121665 = {0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static void car(long[] o) { for (int i = 0; i < 16; i++) { o[i] += (1L << 16); long c = o[i] >> 16; if (i < 15) o[i + 1] += c - 1; else o[0] += 38 * (c - 1); o[i] -= c << 16; } }
    private static void sel(long[] p, long[] q, int b) { long c = ~(b - 1); for (int i = 0; i < 16; i++) { long t = c & (p[i] ^ q[i]); p[i] ^= t; q[i] ^= t; } }
    private static void pack(byte[] o, long[] n) {
        long[] m = new long[16], t = n.clone();
        car(t); car(t); car(t);
        for (int j = 0; j < 2; j++) {
            m[0] = t[0] - 0xffed;
            for (int i = 1; i < 15; i++) { m[i] = t[i] - 0xffff - ((m[i - 1] >> 16) & 1); m[i - 1] &= 0xffff; }
            m[15] = t[15] - 0x7fff - ((m[14] >> 16) & 1);
            int b = (int) ((m[15] >> 16) & 1);
            m[14] &= 0xffff;
            sel(t, m, 1 - b);
        }
        for (int i = 0; i < 16; i++) { o[2 * i] = (byte) t[i]; o[2 * i + 1] = (byte) (t[i] >> 8); }
    }
    private static void unpack(long[] o, byte[] n) { for (int i = 0; i < 16; i++) o[i] = (n[2 * i] & 0xff) + ((long) (n[2 * i + 1] & 0xff) << 8); o[15] &= 0x7fff; }
    private static void A(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] + b[i]; }
    private static void Z(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] - b[i]; }
    private static void M(long[] o, long[] a, long[] b) {
        long[] t = new long[31];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) t[i + j] += a[i] * b[j];
        for (int i = 0; i < 15; i++) t[i] += 38 * t[i + 16];
        System.arraycopy(t, 0, o, 0, 16);
        car(o); car(o);
    }
    private static void inv(long[] o, long[] i) {
        long[] c = i.clone();
        for (int a = 253; a >= 0; a--) { M(c, c, c); if (a != 2 && a != 4) M(c, c, i); }
        System.arraycopy(c, 0, o, 0, 16);
    }
    static void scalarmult(byte[] q, byte[] n, byte[] p) {
        byte[] z = n.clone();
        z[31] = (byte) ((z[31] & 127) | 64); z[0] &= (byte) 248;
        long[] x = new long[80];
        long[] a = new long[16], b = new long[16], c = new long[16], d = new long[16], e = new long[16], f = new long[16];
        long[] xx = new long[16]; unpack(xx, p);
        System.arraycopy(xx, 0, b, 0, 16);
        a[0] = d[0] = 1;
        for (int i = 254; i >= 0; --i) {
            int r = ((z[i >>> 3] & 0xff) >>> (i & 7)) & 1;
            sel(a, b, r); sel(c, d, r);
            A(e, a, c); Z(a, a, c); A(c, b, d); Z(b, b, d);
            M(d, e, e); M(f, a, a); M(a, c, a); M(c, b, e);
            A(e, a, c); Z(a, a, c); M(b, a, a); Z(c, d, f);
            M(a, c, _121665); A(a, a, d); M(c, c, a); M(a, d, f);
            M(d, b, xx); M(b, e, e);
            sel(a, b, r); sel(c, d, r);
        }
        inv(c, c); M(a, a, c); pack(q, a);
    }
    static void scalarmultBase(byte[] q, byte[] n) { byte[] nine = new byte[32]; nine[0] = 9; scalarmult(q, n, nine); }

    // ---------- BLAKE2b (unkeyed) ----------
    private static final long[] IV = {0x6a09e667f3bcc908L, 0xbb67ae8584caa73bL, 0x3c6ef372fe94f82bL, 0xa54ff53a5f1d36f1L,
            0x510e527fade682d1L, 0x9b05688c2b3e6c1fL, 0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L};
    private static final int[][] SG = {
            {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15}, {14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3},
            {11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4}, {7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8},
            {9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13}, {2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9},
            {12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11}, {13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10},
            {6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5}, {10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0}};
    static byte[] blake2b(byte[] in, int outLen) {
        long[] h = IV.clone();
        h[0] ^= 0x01010000L ^ outLen;
        int blocks = Math.max(1, (in.length + 127) / 128);
        for (int bi = 0; bi < blocks; bi++) {
            byte[] blk = new byte[128];
            int n = Math.min(128, in.length - bi * 128);
            if (n > 0) System.arraycopy(in, bi * 128, blk, 0, n);
            boolean last = bi == blocks - 1;
            long t = last ? in.length : (long) (bi + 1) * 128;
            long[] m = new long[16];
            for (int i = 0; i < 16; i++) { long w = 0; for (int j = 7; j >= 0; j--) w = (w << 8) | (blk[8 * i + j] & 0xff); m[i] = w; }
            long[] v = new long[16];
            System.arraycopy(h, 0, v, 0, 8); System.arraycopy(IV, 0, v, 8, 8);
            v[12] ^= t; if (last) v[14] = ~v[14];
            for (int r = 0; r < 12; r++) {
                int[] s = SG[r % 10];
                G(v, 0, 4, 8, 12, m[s[0]], m[s[1]]); G(v, 1, 5, 9, 13, m[s[2]], m[s[3]]);
                G(v, 2, 6, 10, 14, m[s[4]], m[s[5]]); G(v, 3, 7, 11, 15, m[s[6]], m[s[7]]);
                G(v, 0, 5, 10, 15, m[s[8]], m[s[9]]); G(v, 1, 6, 11, 12, m[s[10]], m[s[11]]);
                G(v, 2, 7, 8, 13, m[s[12]], m[s[13]]); G(v, 3, 4, 9, 14, m[s[14]], m[s[15]]);
            }
            for (int i = 0; i < 8; i++) h[i] ^= v[i] ^ v[i + 8];
        }
        byte[] out = new byte[outLen];
        for (int i = 0; i < outLen; i++) out[i] = (byte) (h[i / 8] >>> (8 * (i % 8)));
        return out;
    }
    private static void G(long[] v, int a, int b, int c, int d, long x, long y) {
        v[a] += v[b] + x; v[d] = Long.rotateRight(v[d] ^ v[a], 32);
        v[c] += v[d]; v[b] = Long.rotateRight(v[b] ^ v[c], 24);
        v[a] += v[b] + y; v[d] = Long.rotateRight(v[d] ^ v[a], 16);
        v[c] += v[d]; v[b] = Long.rotateRight(v[b] ^ v[c], 63);
    }
}
