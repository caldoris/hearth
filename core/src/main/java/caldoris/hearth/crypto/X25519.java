package caldoris.hearth.crypto;

import java.math.BigInteger;

public final class X25519 {
    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger A24 = BigInteger.valueOf(121665);

    private X25519() {
    }

    public static byte[] scalarMult(byte[] scalar, byte[] u) {
        if (scalar.length != 32 || u.length != 32) {
            throw new IllegalArgumentException("X25519 keys are 32 bytes");
        }
        byte[] k = scalar.clone();
        k[0] &= (byte) 248;
        k[31] &= (byte) 127;
        k[31] |= (byte) 64;
        byte[] uc = u.clone();
        uc[31] &= (byte) 127;

        BigInteger kInt = decodeLittleEndian(k);
        BigInteger x1 = decodeLittleEndian(uc).mod(P);
        BigInteger x2 = BigInteger.ONE;
        BigInteger z2 = BigInteger.ZERO;
        BigInteger x3 = x1;
        BigInteger z3 = BigInteger.ONE;
        boolean swap = false;

        for (int t = 254; t >= 0; t--) {
            boolean kt = kInt.testBit(t);
            if (swap != kt) {
                BigInteger tmp = x2; x2 = x3; x3 = tmp;
                tmp = z2; z2 = z3; z3 = tmp;
            }
            swap = kt;

            BigInteger a = x2.add(z2).mod(P);
            BigInteger aa = a.multiply(a).mod(P);
            BigInteger b = x2.subtract(z2).mod(P);
            BigInteger bb = b.multiply(b).mod(P);
            BigInteger e = aa.subtract(bb).mod(P);
            BigInteger c = x3.add(z3).mod(P);
            BigInteger d = x3.subtract(z3).mod(P);
            BigInteger da = d.multiply(a).mod(P);
            BigInteger cb = c.multiply(b).mod(P);
            BigInteger s = da.add(cb).mod(P);
            BigInteger df = da.subtract(cb).mod(P);
            x3 = s.multiply(s).mod(P);
            z3 = x1.multiply(df.multiply(df).mod(P)).mod(P);
            x2 = aa.multiply(bb).mod(P);
            z2 = e.multiply(aa.add(A24.multiply(e)).mod(P)).mod(P);
        }
        if (swap) {
            BigInteger tmp = x2; x2 = x3; x3 = tmp;
            tmp = z2; z2 = z3; z3 = tmp;
        }
        BigInteger result = x2.multiply(z2.modPow(P.subtract(BigInteger.valueOf(2)), P)).mod(P);
        return encodeLittleEndian(result);
    }

    public static byte[] publicKey(byte[] privateScalar) {
        byte[] base = new byte[32];
        base[0] = 9;
        return scalarMult(privateScalar, base);
    }

    private static BigInteger decodeLittleEndian(byte[] b) {
        byte[] be = new byte[b.length];
        for (int i = 0; i < b.length; i++) {
            be[i] = b[b.length - 1 - i];
        }
        return new BigInteger(1, be);
    }

    private static byte[] encodeLittleEndian(BigInteger n) {
        byte[] be = n.toByteArray();
        byte[] le = new byte[32];
        for (int i = 0; i < be.length && i < 33; i++) {
            int dst = be.length - 1 - i;
            if (dst < 0 || i >= 32) {
                continue;
            }
            le[i] = be[dst];
        }
        return le;
    }
}
