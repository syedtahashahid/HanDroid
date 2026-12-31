package com.phoneagent.app;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** Takes API keys from a file in the app's own folder, which other apps cannot reach, stores them encrypted and deletes the file. */
final class KeyFile {
    private KeyFile() {}

    static void take(Context c) {
        File dir = c.getExternalFilesDir(null), f = dir == null ? null : new File(dir, "keys.txt");
        if (f == null || !f.isFile()) return;
        try {
            Map<String, String> m = new HashMap<>();
            for (String l : Files.readAllLines(f.toPath())) {
                int at = l.indexOf('=');
                if (at > 0) m.put(l.substring(0, at).trim().toLowerCase(java.util.Locale.ROOT), l.substring(at + 1).trim().replaceAll("^[\"']|[\"']$", ""));
            }
            int n = 0;
            for (Provider p : Provider.values()) {
                String k = m.get(p.name().toLowerCase(java.util.Locale.ROOT));
                if (k != null && p == Provider.CLOUDFLARE && m.containsKey("cloudflare_account")) k = m.get("cloudflare_account") + ":" + k;
                if (k != null && p.accepts(k)) { KeyStoreBox.save(c, p, k); n++; }
            }
            Log.w("PhoneAgent", "keys taken from the file: " + n);
        } catch (Exception e) { Log.w("PhoneAgent", "key file: " + e.getClass().getSimpleName()); }
        finally { if (!f.delete()) Log.w("PhoneAgent", "the key file could not be deleted"); }
    }
}
