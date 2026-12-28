package caldoris.hearth.crypto;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

public final class CryptoBox {
    private static final String KEY_AGREEMENT_ALGORITHM = "X25519";
    private static final String KEY_PAIR_ALGORITHM = "X25519";
    private static final int GCM_NONCE_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    static {
        caldoris.hearth.util.JceUnlock.ensure();
    }

    private CryptoBox() {
    }

    private static final byte[] X509_PREFIX = hex("302a300506032b656e032100");
    private static final byte[] PKCS8_PREFIX = hex("302e020100300506032b656e04220420");

    private static boolean jdkHasX25519() {
        if (System.getProperty("hearth.pureCrypto") != null) {
            return false;
        }
        try {
            KeyFactory.getInstance(KEY_PAIR_ALGORITHM);
            return true;
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    public static KeyPair generateIdentityKeyPair() {
        if (jdkHasX25519()) {
            try {
                return KeyPairGenerator.getInstance(KEY_PAIR_ALGORITHM).generateKeyPair();
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
        byte[] priv = new byte[32];
        RANDOM.nextBytes(priv);
        byte[] pub = X25519.publicKey(priv);
        return new KeyPair(new RawKey(true, concat(X509_PREFIX, pub)), new RawKey(false, concat(PKCS8_PREFIX, priv)));
    }

    public static PrivateKey decodePrivateKey(byte[] pkcs8) {
        if (jdkHasX25519()) {
            try {
                return KeyFactory.getInstance(KEY_PAIR_ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
            } catch (Exception e) {
                throw new IllegalArgumentException("Malformed private key", e);
            }
        }
        requirePrefix(pkcs8, PKCS8_PREFIX, "private");
        return new RawKey(false, pkcs8.clone());
    }

    public static String encodePublicKey(PublicKey publicKey) {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    public static PublicKey decodePublicKey(String base64) {
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            if (jdkHasX25519()) {
                KeyFactory keyFactory = KeyFactory.getInstance(KEY_PAIR_ALGORITHM);
                return keyFactory.generatePublic(new X509EncodedKeySpec(bytes));
            }
            requirePrefix(bytes, X509_PREFIX, "public");
            return new RawKey(true, bytes);
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed public key received from the backend", e);
        }
    }

    public static byte[] deriveSharedKey(PrivateKey myPrivateKey, PublicKey theirPublicKey) {
        try {
            byte[] sharedSecret;
            if (jdkHasX25519()) {
                KeyAgreement keyAgreement = KeyAgreement.getInstance(KEY_AGREEMENT_ALGORITHM);
                keyAgreement.init(myPrivateKey);
                keyAgreement.doPhase(theirPublicKey, true);
                sharedSecret = keyAgreement.generateSecret();
            } else {
                byte[] priv = tail32(myPrivateKey.getEncoded());
                byte[] pub = tail32(theirPublicKey.getEncoded());
                sharedSecret = X25519.scalarMult(priv, pub);
                boolean allZero = true;
                for (byte b : sharedSecret) {
                    allZero &= b == 0;
                }
                if (allZero) {
                    throw new IllegalStateException("Rejected a low-order public key");
                }
            }
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return sha256.digest(sharedSecret);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to derive a shared key", e);
        }
    }

    public static byte[] randomAesKey() {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return key;
    }

    public static final class Sealed {
        private final String nonceBase64;
        private final String ciphertextBase64;

        public Sealed(String nonceBase64, String ciphertextBase64) {
            this.nonceBase64 = nonceBase64;
            this.ciphertextBase64 = ciphertextBase64;
        }

        public String nonceBase64() { return nonceBase64; }

        public String ciphertextBase64() { return ciphertextBase64; }
    }

    public static Sealed encrypt(byte[] aesKey, String plaintext) {
        try {
            byte[] nonce = new byte[GCM_NONCE_LENGTH_BYTES];
            RANDOM.nextBytes(nonce);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));

            return new Sealed(
                    Base64.getEncoder().encodeToString(nonce),
                    Base64.getEncoder().encodeToString(ciphertext));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encrypt message", e);
        }
    }

    public static String decrypt(byte[] aesKey, String nonceBase64, String ciphertextBase64) {
        try {
            byte[] nonce = Base64.getDecoder().decode(nonceBase64);
            byte[] ciphertext = Base64.getDecoder().decode(ciphertextBase64);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt message (wrong key, or it was tampered with)", e);
        }
    }

    public static String encodeKey(byte[] rawKey) {
        return Base64.getEncoder().encodeToString(rawKey);
    }

    public static byte[] decodeKey(String base64) {
        return Base64.getDecoder().decode(base64);
    }

    private static final class RawKey implements PublicKey, PrivateKey {
        private static final long serialVersionUID = 1L;
        private final boolean isPublic;
        private final byte[] der;

        RawKey(boolean isPublic, byte[] der) {
            this.isPublic = isPublic;
            this.der = der;
        }

        @Override
        public String getAlgorithm() { return "X25519"; }

        @Override
        public String getFormat() { return isPublic ? "X.509" : "PKCS#8"; }

        @Override
        public byte[] getEncoded() { return der.clone(); }
    }

    private static byte[] tail32(byte[] der) {
        return Arrays.copyOfRange(der, der.length - 32, der.length);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static void requirePrefix(byte[] der, byte[] prefix, String what) {
        if (der.length != prefix.length + 32 || !Arrays.equals(Arrays.copyOf(der, prefix.length), prefix)) {
            throw new IllegalArgumentException("Not an X25519 " + what + " key");
        }
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return out;
    }
}
