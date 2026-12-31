package com.phoneagent.app;

import java.net.InetAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns web pages and search results into text. No Android imports, so it runs in plain JVM tests. */
final class WebText {
    private WebText() {}

    private static final Pattern LINK = Pattern.compile("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]*)\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern PART = Pattern.compile("<a[^>]*class=\"result__snippet\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"'()]+", Pattern.CASE_INSENSITIVE);

    /** {address, title, summary} of each result, without advertisements. */
    static List<String[]> results(String html, int most) {
        List<String[]> out = new ArrayList<>();
        Matcher m = LINK.matcher(html);
        while (m.find() && out.size() < most) {
            String u = m.group(1).replace("&amp;", "&");
            int at = u.indexOf("uddg=");
            if (at >= 0) try { u = URLDecoder.decode(u.substring(at + 5).split("&")[0], StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { continue; }
            if (!u.startsWith("http") || u.contains("duckduckgo.com/")) continue;
            Matcher p = PART.matcher(html);
            int end = html.indexOf("class=\"result__a\"", m.end());
            String about = p.find(m.end()) && (end < 0 || p.start() < end) ? text(p.group(1)) : "";
            out.add(new String[] {u, text(m.group(2)), about});
        }
        return out;
    }

    static String text(String html) {
        String s = html.replaceAll("(?is)<!--.*?-->", " ").replaceAll("(?is)<(script|style|noscript|svg|head|nav|footer|template|iframe)\\b.*?</\\1\\s*>", " ")
            .replaceAll("(?i)<(br|/p|/div|/li|/tr|/h[1-6]|/section|/article|/table)\\b[^>]*>", "\n").replaceAll("(?i)</t[dh]>", " | ").replaceAll("(?i)<li\\b[^>]*>", "- ")
            .replaceAll("(?s)<[^>]*>", "");
        s = entities(s);
        return s.replaceAll("[ \\t\\x0B\\f\\r\\u00a0]+", " ").replaceAll(" ?\n[ \n]*", "\n").trim();
    }

    private static String entities(String s) {
        Matcher m = Pattern.compile("&(#x?[0-9a-fA-F]{1,6}|[a-z]{2,6});").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String e = m.group(1), r;
            try {
                r = e.startsWith("#x") ? new String(Character.toChars(Integer.parseInt(e.substring(2), 16))) : e.startsWith("#") ? new String(Character.toChars(Integer.parseInt(e.substring(1))))
                    : e.equals("amp") ? "&" : e.equals("lt") ? "<" : e.equals("gt") ? ">" : e.equals("quot") ? "\"" : e.equals("apos") ? "'" : e.equals("nbsp") ? " " : e.equals("ndash") || e.equals("mdash") ? "-" : m.group();
            } catch (IllegalArgumentException x) { r = ""; }
            m.appendReplacement(b, Matcher.quoteReplacement(r));
        }
        return m.appendTail(b).toString();
    }

    static List<String> links(String said) {
        List<String> out = new ArrayList<>();
        for (Matcher m = URL.matcher(said); m.find(); ) out.add(m.group().replaceAll("[.,;:!?]+$", ""));
        return out;
    }

    /** Only ordinary web addresses, without a name, password or unusual port. */
    static boolean ordinary(String url) {
        try {
            URI u = new URI(url);
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null && (u.getPort() == -1 || u.getPort() == 443);
        } catch (java.net.URISyntaxException e) { return false; }
    }

    /** An address in the user's own network, such as the router. */
    static boolean local(InetAddress a) {
        byte[] b = a.getAddress();
        return a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()
            || b.length == 16 && (b[0] & 0xfe) == 0xfc || b.length == 4 && ((b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64 || b[0] == 0);
    }
}
