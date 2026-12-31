package com.phoneagent.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** Decides what heard and spoken text means. No Android imports, so it runs in plain JVM tests. */
final class Speech {
    private Speech() {}

    private static final Set<String> STOP = Set.of("stop", "stop it", "wait stop", "please stop", "cancel", "cancel that", "cancel it",
        "ruko", "ruk jao", "bas", "bas karo", "رکو", "رک جاؤ", "رک جاو", "بس", "بس کرو", "रुको", "रुक जाओ", "बस", "توقف", "قف");
    private static final Set<String> BYE = Set.of("stop listening", "goodbye", "good bye", "bye", "bye bye", "end session", "exit",
        "khuda hafiz", "allah hafiz", "خدا حافظ", "اللہ حافظ", "سننا بند کرو", "अलविदा", "مع السلامة");
    /** Ends listening when nothing is running. */
    private static final Set<String> DONE = Set.of("thanks", "thank you", "thank you so much", "thanks a lot", "ok thanks", "okay thanks", "ok thank you",
        "that s all", "thats all", "that is all", "thanks that s all", "no thanks", "no thank you", "nothing", "nothing else", "no that s all", "i m done",
        "im done", "we re done", "never mind", "nevermind", "shukriya", "bas shukriya", "nahi shukriya", "شکریہ", "بس شکریہ", "نہیں شکریہ", "بہت شکریہ",
        "धन्यवाद", "शुक्रिया", "شكرا", "لا شكرا");
    private static final Set<String> YES = Set.of("yes", "yeah", "yep", "ok", "okay", "sure", "allow", "allow it", "do it", "go ahead",
        "yes please", "yes allow", "yes do it", "confirm", "haan", "han", "ji", "ji haan", "theek hai", "ہاں", "جی", "جی ہاں", "ٹھیک ہے",
        "اجازت ہے", "हाँ", "हां", "जी", "ठीक है", "نعم", "موافق");

    static String normal(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    static boolean isStop(String s) { return STOP.contains(normal(s)); }
    static boolean isBye(String s) {
        String n = normal(s);
        if (BYE.contains(n)) return true;
        // Several polite closing phrases in a row, and nothing else.
        String end = "you can (?:close|stop|go|rest)(?: now)?|(?:i )?(?:do not|dont|don t) need anything(?: else)?(?: now)?|(?:that is|thats|that s) (?:all|it)|good ?bye|bye|allah hafiz|khuda hafiz";
        return n.matches(".*\\b(?:" + end + ")\\b.*") && n.replaceAll("\\b(?:" + end + "|thank you|thanks|so much|very much|okay|ok|now|shukriya|bas)\\b", "").trim().isEmpty();
    }
    static boolean isDone(String s) { return DONE.contains(normal(s)) || isBye(s) || isStop(s); }
    static boolean isYes(String s) { return YES.contains(normal(s)); }

    /**
     * Removes the app's own voice from what the microphone heard while it was speaking.
     * Returns what is left, or an empty string when it was only an echo.
     */
    static String withoutEcho(String heard, String spoken) {
        String h = normal(heard);
        if (h.isEmpty()) return "";
        Set<String> own = new HashSet<>(List.of(normal(spoken).split(" ")));
        String[] words = h.split(" ");
        int same = 0, lead = 0;
        for (String w : words) if (own.contains(w)) same++;
        if (same * 10 >= words.length * 7) return "";
        while (lead < words.length && own.contains(words[lead])) lead++;
        if (lead < 3) return heard.trim();
        return String.join(" ", List.of(words).subList(lead, words.length));
    }

    /** Language of a reply, judged by its script, so the right voice reads it. */
    static String language(String text, String chosen) {
        int arabic = 0, hindi = 0, latin = 0;
        for (char c : text.toCharArray()) {
            Character.UnicodeBlock b = Character.UnicodeBlock.of(c);
            if (b == Character.UnicodeBlock.ARABIC) arabic++;
            else if (b == Character.UnicodeBlock.DEVANAGARI) hindi++;
            else if (Character.isLetter(c)) latin++;
        }
        if (arabic > latin && arabic >= hindi) return chosen.startsWith("ar") ? chosen : "ur-PK";
        if (hindi > latin) return "hi-IN";
        return chosen.equals(Roman.MIXED) && Roman.spoken(text) ? "hi-IN" : "en-US";
    }

    /** Removes hidden thinking and formatting that should not be read aloud. */
    static String clean(String s) {
        return s.replaceAll("(?s)<think>.*?(</think>|$)", "").replaceAll("https?://\\S+", "").replaceAll("[*_`#>|]+", "")
            .replaceAll("\\s+", " ").trim();
    }

    /** Cuts a reply into sentences as it arrives, so speaking can start early. */
    static final class Sentences {
        private final Consumer<String> out;
        private final StringBuilder all = new StringBuilder();
        private int used;
        final List<String> said = new ArrayList<>();

        Sentences(Consumer<String> out) { this.out = out; }

        void add(String part) {
            all.append(part);
            // Hold everything while a thinking block is open, or while its opening tag may still be arriving.
            String rest = all.substring(used);
            int open = rest.indexOf("<think>"), shut = rest.indexOf("</think>");
            if (open >= 0 && shut < 0 || rest.startsWith("<") && rest.length() < 7) return;
            if (open >= 0) used += shut + 8;
            for (int i = used; i < all.length(); i++) {
                char c = all.charAt(i);
                boolean hard = c == '\n' || c == '۔' || c == '।' || c == '؟';
                boolean soft = (c == '.' || c == '!' || c == '?') && i + 1 < all.length() && Character.isWhitespace(all.charAt(i + 1));
                if (hard || soft) emit(i + 1);
            }
        }

        void end() { emit(all.length()); }

        private void emit(int to) {
            String s = clean(all.substring(used, to));
            used = to;
            if (normal(s).isEmpty()) return;
            said.add(s);
            out.accept(s);
        }
    }
}
