package com.phoneagent.app;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/** Rules for file names and folders. No Android imports, so it runs in JVM tests. */
final class FileNames {
    private FileNames() {}

    private static final Set<String> PHOTO = Set.of("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "dng"), VIDEO = Set.of("mp4", "mkv", "3gp", "mov", "webm", "avi"),
        AUDIO = Set.of("mp3", "m4a", "ogg", "opus", "wav", "flac", "aac", "amr"), TEXT = Set.of("txt", "csv", "md", "json", "xml", "html", "htm", "log", "srt", "vcf", "ics", "ini", "yml"),
        OFFICE = Set.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "epub", "rtf"), ARCHIVE = Set.of("zip", "rar", "7z", "gz", "tar");

    static String ending(String name) {
        int i = name.lastIndexOf('.');
        return i < 1 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String kind(String name) {
        String e = ending(name);
        return PHOTO.contains(e) ? "photo" : VIDEO.contains(e) ? "video" : AUDIO.contains(e) ? "audio" : OFFICE.contains(e) || TEXT.contains(e) ? "document"
            : ARCHIVE.contains(e) ? "archive" : e.equals("apk") || e.equals("apks") || e.equals("xapk") ? "installer" : "other";
    }

    /** Kinds of file a person wants to open, unlike scripts and leftovers. */
    static boolean result(String name) {
        String k = kind(name), e = ending(name);
        return !name.startsWith(".") && (Set.of("photo", "video", "audio", "document").contains(k) || Set.of("csv", "txt", "md", "html", "svg", "json", "zip", "xlsx", "pptx", "docx", "pdf").contains(e));
    }

    /** "v" kept from "low" to "high". */
    static int between(int v, int low, int high) { return Math.max(low, Math.min(Math.max(low, high), v)); }

    static boolean text(String name) { return TEXT.contains(ending(name)); }

    /** True when every word appears in the name or, failing that, somewhere in the path. */
    static boolean matches(String path, String words) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String w : words.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!p.contains(w)) return false;
        return true;
    }

    /** The file for a path from the AI, or null when it lies outside the user's storage or in the private folders of apps. */
    static File inside(File root, String path) throws IOException {
        File base = root.getCanonicalFile();
        String p = path.trim();
        File f = (p.startsWith(base.getPath() + "/") || p.startsWith(root.getPath() + "/") ? new File(p) : new File(base, p)).getCanonicalFile();
        if (!f.getPath().startsWith(base.getPath() + "/")) return null;
        String rest = f.getPath().substring(base.getPath().length() + 1);
        return rest.equals("Android") || rest.startsWith("Android/") && !rest.startsWith("Android/media/") ? null : f;
    }

    private static final java.util.regex.Pattern MKDIR = java.util.regex.Pattern.compile("mkdir\\s+(?:-\\w+\\s+)*[\"']?(?:/sdcard|/storage/emulated/0)/([^\"';&|\\n]+?)/?[\"']?\\s*(?:[;&|\\n]|$)");
    private static final java.util.regex.Pattern NAMED = java.util.regex.Pattern.compile("\\b(Download|Documents|Pictures|Music|Movies|DCIM)s?/([\\w-]+(?:/[\\w-]+)*)", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** The phone folder a shell command makes, below the phone's storage, or "". */
    static String made(String command) {
        java.util.regex.Matcher m = MKDIR.matcher(command);
        return m.find() ? m.group(1) : "";
    }

    /** A folder such as Download/Trip in the user's words, or "". */
    static String named(String words) {
        java.util.regex.Matcher m = NAMED.matcher(words);
        String last = "";
        while (m.find()) last = m.group(1).substring(0, 1).toUpperCase(Locale.ROOT) + m.group(1).substring(1) + "/" + m.group(2);
        return last;
    }

    static String size(long b) { return b < 1000 ? b + " B" : b < 1000000 ? b / 1000 + " KB" : b < 1000000000 ? b / 1000000 + " MB" : String.format(Locale.ROOT, "%.1f GB", b / 1e9); }
}
