package com.example.fitsync.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.security.KeyStore;
import java.util.Locale;

/**
 * Face login needs two things on THIS phone: the face the member enrolled (a number list, not a photo)
 * and the credential that signs them in. Both live in Keystore-encrypted storage, saved only after a
 * normal password login on this phone while "Allow face check-in" is on and a profile photo exists.
 */
public final class FaceVault {

    private static final String FILE = "fitsync_face_vault";   // excluded from backups (res/xml/backup_rules.xml, data_extraction_rules.xml)
    private static final String TAG = "FaceLogin";
    private static final String MASTER_KEY_ALIAS = "_androidx_security_master_key_";   // MasterKey.Builder's default key name

    private FaceVault() { }

    /**
     * Opens the vault. If it cannot be opened (for example the file came back from a backup or a
     * reinstall but the phone's key that unlocks it did not), it is wiped and started again empty, so
     * the next password login can enrol the face again instead of face login staying broken forever.
     */
    private static SharedPreferences prefs(Context context) throws Exception {
        Context app = context.getApplicationContext();
        synchronized (FaceVault.class) {
            try {
                return open(app);
            } catch (Exception first) {
                Log.w(TAG, "face vault unreadable, starting a new one", first);
                app.deleteSharedPreferences(FILE);
            }
            try {
                return open(app);
            } catch (Exception second) {
                // the phone's key itself is unusable: remove it too (only this vault uses it), then try once more
                Log.w(TAG, "face vault key unusable, creating a new key", second);
                app.deleteSharedPreferences(FILE);
                try {
                    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                    ks.load(null);
                    ks.deleteEntry(MASTER_KEY_ALIAS);
                } catch (Exception ignored) { }
                return open(app);
            }
        }
    }

    private static SharedPreferences open(Context app) throws Exception {
        MasterKey key = new MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
        return EncryptedSharedPreferences.create(app, FILE, key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
    }

    private static String id(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isEnrolled(Context context, String email) {
        try {
            SharedPreferences p = prefs(context);
            return p.contains("pw:" + id(email)) && p.contains("emb:" + id(email));
        } catch (Exception e) {
            return false;
        }
    }

    public static void save(Context context, String email, String password, float[] embedding) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < embedding.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(embedding[i]);
            }
            prefs(context).edit()
                    .putString("pw:" + id(email), password)
                    .putString("emb:" + id(email), sb.toString())
                    .apply();
        } catch (Exception ignored) {
            // face login simply stays unavailable; the password login still works
        }
    }

    /** Keeps only the sign-in credential (used when the member has consent but no usable photo yet). */
    public static void savePassword(Context context, String email, String password) {
        try {
            prefs(context).edit().putString("pw:" + id(email), password).apply();
        } catch (Exception ignored) { }
    }

    public static void saveEmbedding(Context context, String email, float[] embedding) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < embedding.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(embedding[i]);
            }
            prefs(context).edit().putString("emb:" + id(email), sb.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void clearEmbedding(Context context, String email) {
        try {
            prefs(context).edit().remove("emb:" + id(email)).apply();
        } catch (Exception ignored) { }
    }

    public static boolean hasPassword(Context context, String email) {
        return password(context, email) != null;
    }

    public static String password(Context context, String email) {
        try {
            return prefs(context).getString("pw:" + id(email), null);
        } catch (Exception e) {
            return null;
        }
    }

    public static float[] embedding(Context context, String email) {
        try {
            String s = prefs(context).getString("emb:" + id(email), null);
            if (s == null || s.isEmpty()) return null;
            String[] parts = s.split(",");
            float[] out = new float[parts.length];
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i]);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    public static void clear(Context context, String email) {
        try {
            prefs(context).edit().remove("pw:" + id(email)).remove("emb:" + id(email)).apply();
        } catch (Exception ignored) { }
    }
}
