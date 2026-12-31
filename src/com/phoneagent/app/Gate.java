package com.phoneagent.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Safety rules enforced by the app, whatever the model asks for. No Android imports, so it runs in plain JVM tests. */
final class Gate {
    private Gate() {}

    private static final Pattern RISKY = Pattern.compile("(?<!\\p{L})("
        + "pay|pays|paying|payments?|buy|buying|purchas(?:e|es|ing)|place (?:your |my |the |an )?order|order now|checkout|check out|transfer(?:s|ring)?"
        + "|withdraw(?:al|als|ing)?|donat(?:e|es|ing|ions?)|subscrib(?:e|ing)|unsubscrib(?:e|ing)"
        + "|send|sends|sending|post|posting|publish(?:ing)?|shar(?:e|es|ing)|submit(?:s|ting)?"
        + "|call|calling|dial|dialing|book now"
        + "|delet(?:e|es|ing|ion)|remov(?:e|es|ing|al)|eras(?:e|es|ing)|clear (?:all|data|history)|reset|resetting|factory"
        + "|uninstall(?:ing)?|install(?:ing)?|empty trash|empty bin"
        + "|accept(?:ing)?|agree|allow|authori[sz]e|grant|approve"
        + "|sign out|log out|logout|restart|reboot|power off|shut ?down"
        // Urdu, Roman Urdu, Hindi and Arabic
        + "|بھیجیں|بھیجو|بھیج|ادائیگی|ادا کریں|حذف|مٹائیں|ہٹائیں|خریدیں|کال|شیئر|اجازت|منتقل"
        + "|bhejo|bhejen|bhej|khareedo|khareedein|mitao|mitaen|hatao"
        + "|भेजें|भेजो|भुगतान|हटाएं|हटाएँ|मिटाएं|खरीदें|कॉल|साझा करें"
        + "|إرسال|ارسال|دفع|شراء|اتصال|موافق|مسح|إزالة|مشاركة|تحويل"
        // Spanish, Portuguese, French, German, Italian, Turkish, Indonesian
        + "|enviar|pagar|comprar|eliminar|borrar|excluir|apagar|compartir|compartilhar|llamar|ligar|aceptar|aceitar"
        + "|envoyer|payer|acheter|supprimer|partager|appeler|accepter"
        + "|senden|bezahlen|zahlen|kaufen|löschen|teilen|anrufen|akzeptieren"
        + "|invia|paga|acquista|elimina|condividi|chiama|gönder|öde|satın al|sil|paylaş|kirim|bayar|beli|hapus)(?!\\p{L})");

    /**
     * Returns why the user must confirm, or null when the action may proceed. Inside an allowed app only serious things ask:
     * money, sending or publishing, calling, deleting, installing, accepting terms and giving access.
     */
    static String risk(String label, String purpose, boolean modelSaysRisky) {
        if (modelSaysRisky) return "the AI marked this step as risky";
        String hit = hit(label);
        if (hit == null) hit = hit(purpose);
        return hit == null ? null : "it may involve \"" + hit + "\"";
    }

    static String hit(String s) {
        if (s == null) return null;
        String words = s.replaceAll("(\\p{Ll})(\\p{Lu})", "$1 $2").replaceAll("[_\\-./:]+", " ").toLowerCase(Locale.ROOT)
            .replace("in order to", "to");
        Matcher m = RISKY.matcher(words);
        return m.find() ? m.group(1) : null;
    }

    /** Screens the agent may never operate: they could widen its own permissions or install software. */
    static boolean blockedPackage(String pkg) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.phoneagent.app") || p.endsWith("settings") || p.contains("packageinstaller")
            || p.contains("permissioncontroller") || p.contains("securitypermission") || p.contains("securitycenter");
    }

    private static final Pattern CLOUD = Pattern.compile("apps\\.docs(?!\\.editors)|dropbox|skydrive|onedrive|dubox|terabox|mega\\.privacy|com\\.box\\.");
    private static final Pattern CLOUD_WORDS = Pattern.compile("drive|cloud|dropbox|tera ?box|\\bmega\\b|\\bbox\\b|backup|ڈرائیو|ڈراپ|کلاؤڈ|ड्राइव|क्लाउड");

    /** The user's private online files are opened only when the user speaks of them, never to look for something that is missing on the phone. */
    static boolean unasked(String pkg, String userWords) {
        return CLOUD.matcher(pkg.toLowerCase(Locale.ROOT)).find() && !CLOUD_WORDS.matcher(userWords.toLowerCase(Locale.ROOT)).find();
    }

    /** Android's own settings may be read after the agent opened a harmless page. Installers and permission screens never. */
    static boolean readable(String pkg) { return "com.android.settings".equals(pkg) || "com.oplus.wirelesssettings".equals(pkg); }

    private static final Pattern MONEY = Pattern.compile("bank|hbl|ubl digital|meezan|alfalah|nayapay|sadapay|jazzcash|mobilinkcustomer"
        + "|easypaisa|telenor\\.phoenix|epay|paypal|payoneer|transferwise|wallet|binance|coinbase|crypto|finshell|upaisa|zindigi");

    /** Banking, wallet and trading apps, judged by package and app name. Never read, photographed or operated. */
    static boolean moneyApp(String packageAndName) {
        return packageAndName != null && MONEY.matcher(packageAndName.toLowerCase(Locale.ROOT)).find();
    }

    /** Converts a 0-999 position (1000 is accepted as the edge) to a pixel inside the screen. */
    static int px(int thousandths, int size) {
        if (thousandths < 0 || thousandths > 1000) throw new IllegalArgumentException("coordinates must be 0-999");
        return Math.min(size - 1, Math.round(thousandths / 1000f * size));
    }
}
