package app.tessel;

import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The backup's optional password: AES-256-GCM, its key drawn from the password with PBKDF2-SHA256 and a random salt.
 * The phone keeps that key and its salt, so the automatic backup needs nothing typed; never the password. Forgotten,
 * the file can't be opened: not by Tessel, not by anyone.
 */
final class Seal {
    static final String KEY = "backup_seal_key", SALT = "backup_seal_salt";
    static final int ITER = 200_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Seal() {}

    static boolean on(SharedPreferences p) { return p.getString(KEY, null) != null && p.getString(SALT, null) != null; }

    /** Slow on purpose (a guess costs as much): call it off the main thread. */
    static byte[] derive(String password, byte[] salt, int iter) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iter, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    /** A new password: a new salt, the key kept. Off the main thread. */
    static void set(SharedPreferences p, String password) throws GeneralSecurityException {
        byte[] salt = random(16);
        p.edit().putString(KEY, b64(derive(password, salt, ITER))).putString(SALT, b64(salt)).commit();
    }

    static void clear(SharedPreferences p) { p.edit().remove(KEY).remove(SALT).apply(); }

    static byte[] key(SharedPreferences p) { return Base64.getDecoder().decode(p.getString(KEY, "")); }

    static byte[] salt(SharedPreferences p) { return Base64.getDecoder().decode(p.getString(SALT, "")); }

    /** iv (12 bytes) then the ciphertext with its tag. */
    static byte[] close(byte[] key, byte[] plain) throws GeneralSecurityException {
        byte[] iv = random(12);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] body = c.doFinal(plain), out = Arrays.copyOf(iv, 12 + body.length);
        System.arraycopy(body, 0, out, 12, body.length);
        return out;
    }

    /** What close made; a wrong key or a changed byte throws (AEADBadTagException). */
    static byte[] open(byte[] key, byte[] sealed) throws GeneralSecurityException {
        if (sealed.length < 12 + 16) throw new GeneralSecurityException("too short");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, sealed, 0, 12));
        return c.doFinal(sealed, 12, sealed.length - 12);
    }

    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }

    static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }

    private static byte[] random(int n) { byte[] b = new byte[n]; RANDOM.nextBytes(b); return b; }

    static void selfCheck() {
        try {
            byte[] salt = random(16), k = derive("cheval", salt, 1000), plain = "{\"tessel\":1}".getBytes(StandardCharsets.UTF_8);
            byte[] s = close(k, plain);
            if (!Arrays.equals(open(derive("cheval", salt, 1000), s), plain)) throw new AssertionError("round trip");
            try { open(derive("chevaux", salt, 1000), s); throw new AssertionError("a wrong password opened it"); }
            catch (GeneralSecurityException expected) { /* refused, as it must be */ }
            s[20] ^= 1;
            try { open(k, s); throw new AssertionError("a changed byte went through"); }
            catch (GeneralSecurityException expected) { /* refused */ }
        } catch (GeneralSecurityException e) {
            throw new AssertionError(e.toString());
        }
    }
}
