package caldoris.hearth.util;

import javax.crypto.Cipher;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.Security;

public final class JceUnlock {
    private static boolean done;

    private JceUnlock() {
    }

    public static synchronized void ensure() {
        if (done) {
            return;
        }
        done = true;
        try {
            if (Cipher.getMaxAllowedKeyLength("AES") >= 256) {
                return;
            }
        } catch (Throwable t) {
            return;
        }
        try {
            Security.setProperty("crypto.policy", "unlimited");
        } catch (Throwable ignored) {
        }
        try {
            Class<?> jceSecurity = Class.forName("javax.crypto.JceSecurity");
            Field restricted = jceSecurity.getDeclaredField("isRestricted");
            restricted.setAccessible(true);
            Field modifiers = Field.class.getDeclaredField("modifiers");
            modifiers.setAccessible(true);
            modifiers.setInt(restricted, restricted.getModifiers() & ~Modifier.FINAL);
            restricted.set(null, Boolean.FALSE);
        } catch (Throwable ignored) {
        }
        try {
            if (Cipher.getMaxAllowedKeyLength("AES") < 256) {
                System.err.println("[Hearth] This Java only allows 128-bit AES keys, so encrypted chat can't work. "
                        + "Use Java 8u161 or newer (for example the Temurin 8 or Azul Zulu 8 builds).");
            }
        } catch (Throwable ignored) {
        }
    }
}
