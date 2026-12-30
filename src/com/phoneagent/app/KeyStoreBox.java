package com.phoneagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores each API key encrypted with a key held by the Android Keystore. */
final class KeyStoreBox {
    private static final String ALIAS = "api_key";

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("secret", Context.MODE_PRIVATE); }

    static void save(Context c, Provider p, String value) throws Exception {
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.ENCRYPT_MODE, key());
        byte[] out = x.doFinal(value.getBytes(StandardCharsets.UTF_8));
        prefs(c).edit().putString(p.name() + "_iv", Base64.encodeToString(x.getIV(), Base64.NO_WRAP))
            .putString(p.name() + "_data", Base64.encodeToString(out, Base64.NO_WRAP)).apply();
    }

    /** Returns the saved key, or null when none is saved or it can no longer be decrypted. */
    static String load(Context c, Provider p) {
        try {
            String iv = prefs(c).getString(p.name() + "_iv", null), data = prefs(c).getString(p.name() + "_data", null);
            if (iv == null || data == null) return null;
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(x.doFinal(Base64.decode(data, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
