package com.phoneagent.app;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Writes spoken Urdu and Hindi in English letters, as people do in chats. No Android imports, so it runs in JVM tests. */
final class Roman {
    private Roman() {}

    /** The language setting for Urdu or Hindi with English words, written in English letters. */
    static final String MIXED = "ur-Latn-PK";

    private static final String[] CONSONANTS = ("क k ख kh ग g घ gh ङ n च ch छ chh ज j झ jh ञ n ट t ठ th ड d ढ dh ण n त t थ th द d ध dh न n प p फ f ब b "
        + "भ bh म m य y र r ल l व w श sh ष sh स s ह h ळ l").split(" ");
    private static final Map<Character, String> LETTER = new HashMap<>(), DOTTED = new HashMap<>(), VOWEL = new HashMap<>(), SIGN = new HashMap<>();
    private static final Map<String, String> WORD = new HashMap<>();
    static {
        put(LETTER, CONSONANTS);
        put(DOTTED, "क q ख kh ग gh ज z फ f ड r ढ rh झ zh".split(" "));
        put(VOWEL, "अ a आ aa इ i ई ii उ u ऊ uu ऋ ri ए e ऐ ai ओ o औ au ऑ o ऍ e ऎ e ऒ o".split(" "));
        put(SIGN, "ा aa ि i ी ii ु u ू uu ृ ri े e ै ai ो o ौ au ॉ o ॅ e ॆ e ॊ o".split(" "));
        // Words with a fixed spelling, and English words that arrive in Hindi letters.
        for (String s : ("है hai|हैं hain|हूँ hoon|हूं hoon|हो ho|था tha|थी thi|थे the|में mein|मैं main|मे mein|मेरा mera|मेरी meri|मेरे mere|मुझे mujhe|मुझको mujhko|और aur|नहीं nahi|"
            + "नही nahi|यह yeh|ये yeh|वह woh|वो woh|वे woh|क्या kya|क्यों kyun|क्यूं kyun|को ko|का ka|की ki|के ke|से se|पर par|पे pe|तो to|भी bhi|ही hi|जी ji|हाँ haan|हां haan|"
            + "कि ke|जो jo|तुम tum|आप aap|हम hum|उसे use|उसको usko|इसे ise|इसको isko|कर kar|करो karo|करें karein|करे kare|कीजिए kijiye|दो do|दें dein|लें lein|दीजिए dijiye|"
            + "फिर phir|फूल phool|फल phal|फेंक phenk|कहाँ kahan|कहां kahan|यहाँ yahan|यहां yahan|वहाँ wahan|वहां wahan|अब ab|सब sab|बस bas|एक aik|बहुत bohat|कुछ kuch|पहले pehle|"
            + "भाई bhai|अम्मी ammi|अब्बू abbu|ज़रा zara|जरा zara|चाहिए chahiye|गया gaya|गई gayi|रहा raha|रही rahi|रहे rahe|वाला wala|वाली wali|वाले wale|कोई koi|नाम naam|"
            + "ओपन open|क्लोज close|क्लिक click|सेंड send|मैसेज message|मेसेज message|कॉल call|काल call|फोन phone|फ़ोन phone|मोबाइल mobile|व्हाट्सएप WhatsApp|"
            + "व्हाट्सऐप WhatsApp|वॉट्सऐप WhatsApp|वॉट्सएप WhatsApp|वाट्सऐप WhatsApp|वाट्सएप WhatsApp|व्हाट्सप WhatsApp|यूट्यूब YouTube|यूटूब YouTube|फेसबुक Facebook|इंस्टाग्राम Instagram|"
            + "टिकटॉक TikTok|गूगल Google|क्रोम Chrome|जीमेल Gmail|मैप Maps|मैप्स Maps|कैमरा camera|फोटो photo|फ़ोटो photo|वीडियो video|विडियो video|अलार्म alarm|टाइमर timer|"
            + "क्लॉक clock|कैलकुलेटर calculator|कैलेंडर calendar|सेटिंग setting|सेटिंग्स settings|स्क्रीन screen|स्क्रॉल scroll|स्वाइप swipe|डाउन down|अप up|बैक back|होम home|स्टॉप stop|"
            + "प्ले play|पॉज़ pause|पॉज pause|नेक्स्ट next|सॉन्ग song|म्यूजिक music|म्यूज़िक music|सर्च search|टाइप type|डिलीट delete|सेव save|शेयर share|डाउनलोड download|इंस्टॉल install|"
            + "नोट note|नोट्स notes|लिस्ट list|ईमेल email|नंबर number|कॉन्टैक्ट contact|ग्रुप group|चैट chat|ऐप app|एप app|वाईफाई WiFi|ब्लूटूथ Bluetooth|रीस्टार्ट restart|ऑन on|ऑफ off|"
            + "ऑफ़ off|ड्रॉ draw|ड्राइंग drawing|सर्कल circle|हार्ट heart|ओके okay|प्लीज़ please|प्लीज please|थैंक्यू thank you|हेलो hello|हैलो hello|मीटिंग meeting|ऑफिस office|"
            + "मिनट minute|डॉट dot|कॉम com").split("\\|")) {
            int i = s.indexOf(' ');
            WORD.put(s.substring(0, i), s.substring(i + 1));
        }
    }

    private static void put(Map<Character, String> m, String[] pairs) { for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i].charAt(0), pairs[i + 1]); }

    private static boolean hindi(char c) { return c >= '\u0900' && c <= '\u097F' && c != '।' && c != '॥'; }

    static String write(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            char c = s.charAt(i);
            if (!hindi(c)) { out.append(c == '।' || c == '॥' ? '.' : c); i++; continue; }
            int j = i;
            while (j < s.length() && hindi(s.charAt(j))) j++;
            String w = s.substring(i, j), known = WORD.get(w);
            out.append(known != null ? known : word(w));
            i = j;
        }
        return out.toString();
    }

    /** One spoken unit: consonants, then a vowel. "a" marks the unwritten vowel, which is often silent. */
    private static String word(String w) {
        w = java.text.Normalizer.normalize(w, java.text.Normalizer.Form.NFD);
        int max = w.length() + 1, n = 0;
        String[] con = new String[max], vow = new String[max];
        boolean[] nasal = new boolean[max];
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (LETTER.containsKey(c)) {
                con[n] = LETTER.get(c);
                if (i + 1 < w.length() && w.charAt(i + 1) == '\u093C') { con[n] = DOTTED.getOrDefault(c, con[n]); i++; }
                vow[n] = "?";
                char next = i + 1 < w.length() ? w.charAt(i + 1) : 0;
                if (next == '\u094D') { vow[n] = ""; i++; } else if (SIGN.containsKey(next)) { vow[n] = SIGN.get(next); i++; }
                n++;
            } else if (VOWEL.containsKey(c)) { con[n] = ""; vow[n++] = VOWEL.get(c); }
            else if ((c == '\u0902' || c == '\u0901') && n > 0) nasal[n - 1] = true;
            else if (c >= '\u0966' && c <= '\u096F') { con[n] = String.valueOf((char) ('0' + c - '\u0966')); vow[n++] = ""; }
        }
        for (int i = n - 1; i >= 0; i--) {
            if (!"?".equals(vow[i])) continue;
            boolean silent = i > 0 && !nasal[i] && (i == n - 1 || !vow[i - 1].isEmpty() && !vow[i + 1].isEmpty() && !con[i + 1].isEmpty());
            vow[i] = silent ? "" : "a";
        }
        int spoken = 0;
        for (int i = 0; i < n; i++) if (!vow[i].isEmpty()) spoken++;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            // Long vowels are doubled only in short closed words: "kaam", "theek", but "kahani".
            boolean full = spoken == 1 && i < n - 1;
            String v = vow[i];
            if (v.equals("aa")) v = full ? "aa" : "a";
            else if (v.equals("ii")) v = full ? "ee" : "i";
            else if (v.equals("uu")) v = full ? "oo" : "u";
            b.append(con[i]).append(v);
            if (nasal[i]) b.append('n');
        }
        return b.toString();
    }

    private static final Set<String> COMMON = new HashSet<>(Set.of("hai", "hain", "hoon", "ho", "mein", "ka", "ki", "ke", "ko", "se", "kar", "karo", "raha", "rahi", "rahe", "nahi",
        "aur", "aap", "ap", "kya", "yeh", "woh", "diya", "gaya", "gayi", "hum", "mujhe", "theek", "ji", "bhi", "abhi", "liye", "kholo", "khol"));

    /** True when text in English letters is really Urdu or Hindi, so the right voice reads it. */
    static boolean spoken(String s) {
        int n = 0;
        for (String w : s.toLowerCase(java.util.Locale.ROOT).split("[^a-z]+")) if (COMMON.contains(w)) n++;
        return n >= 2 || n == 1 && s.trim().split("\\s+").length <= 4;
    }
}
