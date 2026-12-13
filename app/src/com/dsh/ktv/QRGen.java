package com.dsh.ktv;

public class QRGen {
    static final int VERSION = 3;
    static final int SIZE = 21 + 4 * (VERSION - 1);
    static final int DATA_CW = 44;
    static final int ECC_CW = 26;

    public static boolean[][] encode(String text, int mask) {
        byte[] data = text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        if (data.length > 42) throw new IllegalArgumentException("too long");
        // 比特流
        int cap = DATA_CW * 8;
        boolean[] bits = new boolean[cap];
        int p = 0;
        p = put(bits, p, 4, 4);              // byte mode 0100
        p = put(bits, p, 8, data.length);    // 长度
        for (byte b : data) p = put(bits, p, 8, b & 0xff);
        int term = Math.min(4, cap - p);
        p += term;
        while (p % 8 != 0) p++;
        byte[] cw = new byte[DATA_CW];
        for (int i = 0; i < DATA_CW; i++) {
            int v = 0;
            for (int j = 0; j < 8; j++) {
                int idx = i * 8 + j;
                if (idx < cap && bits[idx]) v |= 1 << (7 - j);
            }
            cw[i] = (byte) v;
        }
        for (int i = (p + 7) / 8, k = 0; i < DATA_CW; i++, k++) {
            cw[i] = (byte) (k % 2 == 0 ? 0xEC : 0x11);
        }
        byte[] ecc = rs(cw, ECC_CW);
        byte[] all = new byte[DATA_CW + ECC_CW];
        System.arraycopy(cw, 0, all, 0, DATA_CW);
        System.arraycopy(ecc, 0, all, DATA_CW, ECC_CW);
        return matrix(all, mask);
    }

    static int put(boolean[] bits, int p, int len, int val) {
        for (int i = len - 1; i >= 0; i--) bits[p++] = ((val >>> i) & 1) != 0;
        return p;
    }

    static final int[] EXP = new int[512];
    static final int[] LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x;
            LOG[x] = i;
            x <<= 1;
            if (x >= 0x100) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }

    static int mul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return EXP[LOG[a] + LOG[b]];
    }

    static byte[] rs(byte[] data, int eccLen) {
        int[] gen = new int[eccLen];
        gen[eccLen - 1] = 1;
        int root = 1;
        for (int i = 0; i < eccLen; i++) {
            for (int j = 0; j < eccLen; j++) {
                gen[j] = mul(gen[j], root);
                if (j + 1 < eccLen) gen[j] ^= gen[j + 1];
            }
            root = mul(root, 2);
        }
        int[] rem = new int[eccLen];
        for (byte b : data) {
            int factor = (b & 0xff) ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, eccLen - 1);
            rem[eccLen - 1] = 0;
            for (int j = 0; j < eccLen; j++) rem[j] ^= mul(gen[j], factor);
        }
        byte[] out = new byte[eccLen];
        for (int i = 0; i < eccLen; i++) out[i] = (byte) rem[i];
        return out;
    }

    static boolean[][] matrix(byte[] data, int mask) {
        boolean[][] m = new boolean[SIZE][SIZE];
        boolean[][] fn = new boolean[SIZE][SIZE];

        // 定位图形
        for (int[] c : new int[][]{{0, 0}, {SIZE - 7, 0}, {0, SIZE - 7}}) {
            for (int dy = -1; dy <= 7; dy++) {
                for (int dx = -1; dx <= 7; dx++) {
                    int x = c[0] + dx, y = c[1] + dy;
                    if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) continue;
                    boolean dark = (dx >= 0 && dx <= 6 && (dy == 0 || dy == 6))
                            || (dy >= 0 && dy <= 6 && (dx == 0 || dx == 6))
                            || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4);
                    m[y][x] = dark;
                    fn[y][x] = true;
                }
            }
        }
        // 时序
        for (int i = 8; i < SIZE - 8; i++) {
            m[6][i] = i % 2 == 0;
            m[i][6] = i % 2 == 0;
            fn[6][i] = true;
            fn[i][6] = true;
        }
        // 校正图形 (22,22)
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int x = 22 + dx, y = 22 + dy;
                boolean dark = Math.max(Math.abs(dx), Math.abs(dy)) != 1;
                m[y][x] = dark;
                fn[y][x] = true;
            }
        }
        // 格式信息
        int dat = mask; // ECC M = 00
        int rem = dat << 10;
        for (int i = 14; i >= 10; i--) if (((rem >>> i) & 1) != 0) rem ^= 0x537 << (i - 10);
        int fmt = ((dat << 10) | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, fn, 8, i, bit(fmt, i));
        set(m, fn, 8, 7, bit(fmt, 6));
        set(m, fn, 8, 8, bit(fmt, 7));
        set(m, fn, 7, 8, bit(fmt, 8));
        for (int i = 9; i < 15; i++) set(m, fn, 14 - i, 8, bit(fmt, i));
        for (int i = 0; i < 8; i++) set(m, fn, SIZE - 1 - i, 8, bit(fmt, i));
        for (int i = 8; i < 15; i++) set(m, fn, 8, SIZE - 15 + i, bit(fmt, i));
        set(m, fn, 8, SIZE - 8, true);

        // 数据
        int idx = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < SIZE; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? SIZE - 1 - vert : vert;
                    if (!fn[y][x]) {
                        boolean v = false;
                        if (idx < data.length * 8) {
                            v = ((data[idx >>> 3] >>> (7 - (idx & 7))) & 1) != 0;
                            idx++;
                        }
                        m[y][x] = v;
                    }
                }
            }
        }
        // 掩码
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if (!fn[y][x] && maskBit(mask, x, y)) m[y][x] = !m[y][x];
            }
        }
        return m;
    }

    static boolean bit(int v, int i) {
        return ((v >>> i) & 1) != 0;
    }

    static void set(boolean[][] m, boolean[][] fn, int x, int y, boolean v) {
        m[y][x] = v;
        fn[y][x] = true;
    }

    static boolean maskBit(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            case 7: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
        return false;
    }

}
