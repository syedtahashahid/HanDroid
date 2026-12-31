package com.phoneagent.app;

import java.util.Locale;
import java.util.regex.Pattern;

/** What kind of step the no-questions mode is about to do, to keep a list and a daily limit. No Android imports, so it runs in JVM tests. */
final class NoAsk {
    private NoAsk() {}

    private static final Pattern MONEY = Pattern.compile("(?i)\\b(pay|pays|paying|payments?|buy|buying|purchas\\w*|place order|order now|checkout|check out|transfer\\w*|withdraw\\w*|donat\\w*|subscrib\\w*)\\b|ادائیگی|خریدیں|khareed");
    private static final Pattern DELETE = Pattern.compile("(?i)\\b(delet\\w*|remov\\w*|eras\\w*|uninstall\\w*|reset\\w*|empty trash|empty bin|clear (all|data|history))\\b|حذف|مٹائیں|mitao");
    private static final Pattern CONTACT = Pattern.compile("(?i)\\b(send|sends|sending|post|posting|publish\\w*|reply|call|calling|dial|submit\\w*)\\b|بھیج|کال|bhej");

    /** money, delete, contact or other. "message" is the question that would have been asked; typed text in it does not count. */
    static String kind(String message) {
        String s = message == null ? "" : message;
        if (s.startsWith("Type this text?") || s.startsWith("Paste")) return "other";
        int note = s.indexOf("\n\nAsking because");
        // A command or a message text is content, so only the question itself and the AI's reason are judged.
        String head = note >= 0 ? s.substring(0, note) : s.split("\n\n")[0];
        if (s.startsWith("Press Enter?")) head = s;
        return MONEY.matcher(head).find() ? "money" : DELETE.matcher(head).find() ? "delete" : CONTACT.matcher(head).find() ? "contact" : "other";
    }

    /** True when this step is still asked, although questions are off. */
    static boolean ask(String kind, boolean keepAsking, int contactsToday, int limit) {
        return keepAsking && (kind.equals("money") || kind.equals("delete")) || kind.equals("contact") && limit > 0 && contactsToday >= limit;
    }

    static String line(String message) { String s = message.split("\n")[0].trim(); return s.length() > 120 ? s.substring(0, 120) + "…" : s; }
    static String low(String s) { return s.toLowerCase(Locale.ROOT); }
}
