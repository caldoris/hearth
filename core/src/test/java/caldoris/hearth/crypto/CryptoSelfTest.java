package caldoris.hearth.crypto;

import java.security.*;
import java.util.*;
import javax.crypto.KeyAgreement;

public class CryptoSelfTest {
    static int failures;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) failures++; }
    static byte[] h(String s) { byte[] o = new byte[s.length()/2]; for (int i=0;i<o.length;i++) o[i]=(byte)Integer.parseInt(s.substring(2*i,2*i+2),16); return o; }
    public static void main(String[] a) throws Exception {
        check("RFC7748 vector 1", Arrays.equals(X25519.scalarMult(h("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), h("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")), h("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")));
        check("RFC7748 vector 2", Arrays.equals(X25519.scalarMult(h("4b66e9d4d1b4673c5ad22691957d6af5c11b6421e0ea01d42ca4169e7918ba0d"), h("e5210f12786811d3f4b7959d0538ae2c31dbe7106fc03c3efc4cd549c715a493")), h("95cbde9476e8907d7aade45cb4b873f88b595a68799fa152e6f8f7647aac7957")));
        byte[] ap = h("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a"), bp = h("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb");
        byte[] aPub = X25519.publicKey(ap), bPub = X25519.publicKey(bp);
        check("RFC7748 alice pub", Arrays.equals(aPub, h("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")));
        check("RFC7748 shared", Arrays.equals(X25519.scalarMult(ap, bPub), h("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")));
        SecureRandom r = new SecureRandom(); boolean all = true;
        for (int i = 0; i < 25; i++) {
            KeyPair x = KeyPairGenerator.getInstance("X25519").generateKeyPair(), y = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            byte[] xe = x.getPrivate().getEncoded(), ye = y.getPublic().getEncoded();
            byte[] mine = X25519.scalarMult(Arrays.copyOfRange(xe, xe.length-32, xe.length), Arrays.copyOfRange(ye, ye.length-32, ye.length));
            KeyAgreement ka = KeyAgreement.getInstance("X25519"); ka.init(x.getPrivate()); ka.doPhase(y.getPublic(), true);
            all &= Arrays.equals(mine, ka.generateSecret());
            byte[] pubFromPriv = X25519.publicKey(xe.length >= 32 ? Arrays.copyOfRange(xe, xe.length-32, xe.length) : null);
            byte[] xp = x.getPublic().getEncoded(); all &= Arrays.equals(pubFromPriv, Arrays.copyOfRange(xp, xp.length-32, xp.length));
        }
        check("matches JDK X25519 on 25 random keypairs (secret + public key derivation)", all);
        java.lang.reflect.Method m = CryptoBox.class.getDeclaredMethod("jdkHasX25519"); m.setAccessible(true);
        KeyPair jdk = KeyPairGenerator.getInstance("X25519").generateKeyPair();
        String jdkPubB64 = CryptoBox.encodePublicKey(jdk.getPublic());
        PublicKey viaBox = CryptoBox.decodePublicKey(jdkPubB64);
        check("CryptoBox decodes JDK public key", Arrays.equals(viaBox.getEncoded(), jdk.getPublic().getEncoded()));
        byte[] k1 = CryptoBox.deriveSharedKey(jdk.getPrivate(), viaBox);
        KeyPair other = CryptoBox.generateIdentityKeyPair();
        byte[] s1 = CryptoBox.deriveSharedKey(jdk.getPrivate(), other.getPublic()), s2 = CryptoBox.deriveSharedKey(other.getPrivate(), jdk.getPublic());
        check("CryptoBox shared key symmetric", Arrays.equals(s1, s2));
        CryptoBox.Sealed sealed = CryptoBox.encrypt(s1, "héllo wörld");
        check("AES-GCM round trip", CryptoBox.decrypt(s2, sealed.nonceBase64(), sealed.ciphertextBase64()).equals("héllo wörld"));
        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED"); System.exit(failures == 0 ? 0 : 1);
    }
}
