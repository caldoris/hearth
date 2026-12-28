package caldoris.hearth.crypto;
import java.security.*; import java.security.spec.*; import java.util.*; import javax.crypto.KeyAgreement;
public class PurePathTest {
    public static void main(String[] a) throws Exception {
        int bad = 0;
        for (int i = 0; i < 20; i++) {
            KeyPair pure = CryptoBox.generateIdentityKeyPair();
            KeyPair jdk = KeyPairGenerator.getInstance("X25519").generateKeyPair();
            PrivateKey pp = KeyFactory.getInstance("X25519").generatePrivate(new PKCS8EncodedKeySpec(pure.getPrivate().getEncoded()));
            PublicKey pu = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(pure.getPublic().getEncoded()));
            KeyAgreement ka = KeyAgreement.getInstance("X25519"); ka.init(pp); ka.doPhase(jdk.getPublic(), true);
            byte[] jdkSide = MessageDigest.getInstance("SHA-256").digest(ka.generateSecret());
            byte[] pureSide = CryptoBox.deriveSharedKey(pure.getPrivate(), CryptoBox.decodePublicKey(CryptoBox.encodePublicKey(jdk.getPublic())));
            if (!Arrays.equals(jdkSide, pureSide)) bad++;
            if (!Arrays.equals(pu.getEncoded(), pure.getPublic().getEncoded())) bad++;
            PrivateKey re = CryptoBox.decodePrivateKey(pure.getPrivate().getEncoded());
            if (!Arrays.equals(re.getEncoded(), pure.getPrivate().getEncoded())) bad++;
        }
        System.out.println(bad == 0 ? "PURE PATH OK (interoperates with JDK keys/secrets)" : "PURE PATH FAILURES: " + bad);
        System.exit(bad);
    }
}
