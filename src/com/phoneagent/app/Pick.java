package com.phoneagent.app;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Picks links, numbers and the like out of a text, and spots one-time codes. No Android imports, so it runs in JVM tests. */
final class Pick {
    private Pick() {}

    private static final Pattern LINK = Pattern.compile("(?i)\\b(?:https?://|www\\.)[^\\s<>\"'،]+|\\b[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|org|net|pk|io|dev|app|edu|gov|me|co|info)(?:/[^\\s<>\"'،]*)?");
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w+])\\+?\\(?\\d[\\d ()\\-]{7,17}\\d(?!\\w)");
    private static final Pattern CODE = Pattern.compile("(?<![\\w-])(?=[A-Z0-9-]*\\d)[A-Z0-9]{4,}(?:-[A-Z0-9]{3,})*(?![\\w-])");
    private static final Pattern SECRET = Pattern.compile("(?i)\\b(otp|one[- ]?time|verification|verify|security code|passcode|password|pin|login code|sign[- ]?in code|2fa|cvv|code)\\b|کوڈ|پاس ورڈ");
    private static final Pattern DIGITS = Pattern.compile("(?<!\\d)\\d(?:[ -]?\\d){3,7}(?!\\d)");

    /** One per line, without repeats. "kind" is links, phones, emails or codes. */
    static String from(String text, String kind) {
        Set<String> out = new LinkedHashSet<>();
        String t = kind.equals("links") ? MAIL.matcher(text).replaceAll(" ") : text;
        Pattern p = kind.equals("links") ? LINK : kind.equals("emails") ? MAIL : kind.equals("phones") ? PHONE : kind.equals("codes") ? CODE : null;
        if (p == null) throw new IllegalArgumentException("unknown kind " + kind);
        for (Matcher m = p.matcher(t); m.find(); ) {
            String s = m.group().trim();
            if (kind.equals("links")) s = s.replaceAll("[.,;:!?)\\]]+$", "");
            if (kind.equals("phones") && s.replaceAll("\\D", "").length() < 9) continue;
            out.add(s);
        }
        return String.join("\n", out);
    }

    /** A message with a one-time code or a password. It is never read out, sent or copied by itself. */
    static boolean secret(String s) { return s != null && SECRET.matcher(s).find() && DIGITS.matcher(s).find(); }

    /** A number that may be called: no service codes, which can change settings of the line. */
    static boolean callable(String number) { return number != null && number.matches("\\+?[\\d ()./-]{3,24}") && number.replaceAll("\\D", "").length() >= 3; }
}
