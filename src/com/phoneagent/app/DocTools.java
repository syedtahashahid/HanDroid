package com.phoneagent.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Pure-Java document and structured-data helpers (CSV, text, ZIP/DOCX inspection).
 * No Android imports, so it can be tested offline.
 */
final class DocTools {
    private static final int MAX_OUT = 12000;
    private static final int MAX_READ_BYTES = 2 * 1024 * 1024;

    private DocTools() {}

    static String writeText(File f, String text) throws IOException {
        if (f.isDirectory()) return "That is a folder: " + f.getName();
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(text.getBytes(StandardCharsets.UTF_8)); }
        return "Wrote " + f.getName() + ": " + text.split("\n").length + " lines, " + f.length() + " bytes";
    }

    static String csvSummary(File f, int maxRows) throws IOException {
        if (!f.isFile()) return "Not found: " + f.getName();
        List<String> lines = readLines(f, 5000);
        if (lines.isEmpty()) return "Empty CSV: " + f.getName();
        int limit = Math.max(1, Math.min(20, maxRows <= 0 ? 5 : maxRows));
        StringBuilder sb = new StringBuilder();
        sb.append("file=").append(f.getName()).append(", rows=").append(lines.size()).append("\n");
        sb.append("header=").append(lines.get(0)).append("\n");
        for (int i = 1; i < lines.size() && i <= limit; i++) {
            sb.append(i).append(": ").append(lines.get(i)).append("\n");
        }
        return trim(sb.toString());
    }

    static String csvFilter(File src, String query, File dst) throws IOException {
        if (!src.isFile()) return "Not found: " + src.getName();
        if (query == null || query.isEmpty()) return "Query is empty.";
        List<String> lines = readLines(src, 20000);
        if (lines.isEmpty()) return "Empty CSV: " + src.getName();
        String q = query.toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        matched.add(lines.get(0));
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).toLowerCase(Locale.ROOT).contains(q)) matched.add(lines.get(i));
        }
        if (dst != null) {
            if (dst.getParentFile() != null && !dst.getParentFile().exists()) dst.getParentFile().mkdirs();
            try (FileOutputStream out = new FileOutputStream(dst)) {
                out.write((String.join("\n", matched) + "\n").getBytes(StandardCharsets.UTF_8));
            }
            return "Wrote " + (matched.size() - 1) + " matching rows to " + dst.getAbsolutePath();
        }
        StringBuilder sb = new StringBuilder();
        sb.append("matched=").append(matched.size() - 1).append("\n");
        for (int i = 0; i < matched.size() && i <= 30; i++) sb.append(matched.get(i)).append("\n");
        return trim(sb.toString());
    }

    static String textReplace(File src, String find, String replace, File dst) throws IOException {
        if (!src.isFile()) return "Not found: " + src.getName();
        if (find == null || find.isEmpty()) return "Find string is empty.";
        if (src.length() > MAX_READ_BYTES) return "File too large (> 2 MB) for text_replace.";
        String body = readUtf8(src);
        int count = countOccurrences(body, find);
        String updated = body.replace(find, replace == null ? "" : replace);
        File target = dst != null ? dst : src;
        if (target.getParentFile() != null && !target.getParentFile().exists()) target.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(updated.getBytes(StandardCharsets.UTF_8));
        }
        return "Replaced " + count + " occurrence(s) in " + target.getAbsolutePath();
    }

    static String zipList(File f) throws IOException {
        if (!f.isFile()) return "Not found: " + f.getName();
        StringBuilder sb = new StringBuilder();
        int count = 0;
        try (ZipFile zf = new ZipFile(f)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                count++;
                if (count <= 80) sb.append(e.getName()).append(" (").append(e.getSize()).append(" B)\n");
            }
        }
        if (count > 80) sb.append("...and ").append(count - 80).append(" more entries\n");
        return "entries=" + count + "\n" + trim(sb.toString());
    }

    /** Extracts readable plain text from a .docx archive's word/document.xml. */
    static String docxText(File f) throws IOException {
        if (!f.isFile()) return "Not found: " + f.getName();
        try (ZipFile zf = new ZipFile(f)) {
            ZipEntry entry = zf.getEntry("word/document.xml");
            if (entry == null) return "Not a valid .docx file (missing word/document.xml).";
            String xml;
            try (InputStream in = zf.getInputStream(entry)) {
                xml = readStreamUtf8(in, MAX_READ_BYTES);
            }
            String text = xml.replaceAll("</w:p>", "\n")
                .replaceAll("<w:tab/>", "\t")
                .replaceAll("<[^>]+>", "")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'");
            return trim(text.replaceAll("\n{3,}", "\n\n").trim());
        }
    }

    private static List<String> readLines(File f, int maxLines) throws IOException {
        String body = readUtf8(f);
        String[] raw = body.split("\\r?\\n");
        List<String> out = new ArrayList<>(Math.min(raw.length, maxLines));
        for (int i = 0; i < raw.length && i < maxLines; i++) {
            if (!raw[i].isEmpty()) out.add(raw[i]);
        }
        return out;
    }

    private static String readUtf8(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            return readStreamUtf8(in, MAX_READ_BYTES);
        }
    }

    private static String readStreamUtf8(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            int room = maxBytes - buf.size();
            if (room <= 0) break;
            buf.write(chunk, 0, Math.min(n, room));
        }
        return buf.toString(StandardCharsets.UTF_8);
    }

    private static int countOccurrences(String text, String sub) {
        int count = 0, idx = 0;
        while ((idx = text.indexOf(sub, idx)) != -1) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    private static String trim(String s) {
        return s.length() <= MAX_OUT ? s : s.substring(0, MAX_OUT) + "\n...[truncated]";
    }
}
