package com.phoneagent.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Safety rules for shell commands run in the app's native workspace. No Android imports, so it can be tested offline. */
final class ShellGuard {
    static final int MAX_CMD_CHARS = 8000;
    static final int MAX_OUTPUT_BYTES = 16000;
    static final int DEFAULT_TIMEOUT_S = 30;
    static final int MAX_TIMEOUT_S = 120;

    private static final Pattern BLOCKED = Pattern.compile(
        "(^|[;&|`(]\\s*)(su|sudo|reboot|shutdown|poweroff|halt|mkfs(\\.\\w+)?|fdisk|parted|format|mount|umount|insmod|rmmod|modprobe|setenforce|iptables|pm\\s+(un)?install\\S*|cmd\\s+package\\s+(un)?install\\S*|am\\s+force-stop)\\b"
        + "|rm\\s+-[a-zA-Z]*r[a-zA-Z]*f?\\s+(/|/system|/data|/sdcard/?\\s*$|\\*)"
        + "|dd\\s+.*of=/dev/"
        + "|:[(][)][{]:\\|:&[}];:"
        + "|>/dev/(block|sda|mmcblk)"
    );

    private ShellGuard() {}

    /** Returns a reason to refuse the command outright, or null if it is allowed to run (possibly after asking). */
    static String blocked(String cmd) {
        if (cmd == null || cmd.isBlank()) return "Empty command.";
        if (cmd.length() > MAX_CMD_CHARS) return "Command is too long (max " + MAX_CMD_CHARS + " characters).";
        String lower = cmd.toLowerCase(Locale.ROOT);
        if (BLOCKED.matcher(lower).find()) return "Blocked dangerous command.";
        if (PRIVATE.matcher(lower).find()) return "Refused: the private folders of apps are off limits. Use relative paths in the workspace.";
        return null;
    }

    /** Commands that only read, calculate or write where they are told to. Anything else is shown to the user first. */
    private static final Set<String> SAFE = Set.of("echo", "printf", "cat", "ls", "head", "tail", "wc", "sort", "uniq", "cut", "tr", "grep", "egrep", "fgrep", "awk", "sed", "date", "cd",
        "pwd", "mkdir", "touch", "test", "[", "true", "false", "seq", "expr", "bc", "basename", "dirname", "stat", "du", "df", "file", "md5sum", "sha256sum", "find", "tee", "cp", "diff",
        "paste", "rev", "nl", "tac", "cmp", "base64", "xxd", "od", "sleep", "unzip", "tar", "gzip", "gunzip", "zcat", "split", "uname", "cal", "read", "break", "continue", "fold", "comm", ":");
    private static final Set<String> WRITES = Set.of("mkdir", "touch", "tee", "cp", "unzip", "tar", "gzip", "gunzip", "split", "uniq", "xxd", "base64");
    private static final Set<String> KEYWORDS = Set.of("then", "do", "else", "if", "elif", "while", "until", "{", "}", "!", "done", "fi");
    private static final Pattern PRIVATE = Pattern.compile("/data/(data|user|user_de)\\b|/data/app\\b|shared_prefs"),
        OUTSIDE = Pattern.compile("(^|[\\s'\"=<>:({,\\[?*])[/~]|\\$\\{?[A-Z]|\\bstorage\\b|\\\\0?[0-7]{2,3}|\\\\x[0-9a-fA-F]"),
        UP = Pattern.compile("(^|[\\s/'\"=<>])\\.\\.($|[\\s/'\";|&)])"),
        AWK = Pattern.compile("^awk(\\s+(-F\\s*('[^']*'|\"[^\"$`]*\"|[^\\s'\"]+)|-v\\s*\\w+=('[^']*'|\"[^\"]*\"|[^\\s'\"]+)))*\\s+'"),
        SED_WRITES = Pattern.compile("\\s-[a-zA-Z]*i|--in-place|[;/gp0-9'\"{}$]\\s*w\\s");

    /** What a command consists of, read with the shell's own rules for quotes, comments and here-documents. */
    private static final class Parsed {
        final List<String> parts = new ArrayList<>();
        /** Something this reader does not fully understand, so the user decides. */
        boolean unclear;
        boolean redirects;
    }

    private static Parsed parse(String c) {
        Parsed p = new Parsed();
        parse(c, p, 0);
        return p;
    }

    private static void parse(String c, Parsed p, int depth) {
        if (depth > 5) { p.unclear = true; return; }
        StringBuilder b = new StringBuilder();
        List<String[]> here = new ArrayList<>();
        boolean dq = false;
        for (int i = 0; i < c.length(); i++) {
            char x = c.charAt(i), y = i + 1 < c.length() ? c.charAt(i + 1) : 0;
            if (x == '\\') { b.append(x); if (y != 0) b.append(y); i++; continue; }
            if (x == '`') {
                int e = c.indexOf('`', i + 1);
                if (e < 0) { p.unclear = true; return; }
                parse(c.substring(i + 1, e), p, depth + 1);
                b.append('_');
                i = e;
                continue;
            }
            if (x == '$') {
                if (y == '(') {
                    int e = close(c, i + 1);
                    if (e < 0) { p.unclear = true; return; }
                    String in = c.substring(i + 2, e);
                    if (in.startsWith("(") && in.endsWith(")")) { if (in.contains("$(") || in.contains("`")) p.unclear = true; }
                    else parse(in, p, depth + 1);
                    b.append('_');
                    i = e;
                    continue;
                }
                if (y == '{') {
                    int e = c.indexOf('}', i);
                    if (e < 0 || !c.substring(i + 2, e).matches("\\w+")) p.unclear = true;
                }
                if (!dq && (y == '\'' || y == '"')) p.unclear = true;
                b.append(x);
                continue;
            }
            if (x == '"') { dq = !dq; b.append(x); continue; }
            if (dq) { b.append(x); continue; }
            if (x == '\'') {
                int e = c.indexOf('\'', i + 1);
                if (e < 0) { p.unclear = true; return; }
                b.append(c, i, e + 1);
                i = e;
                continue;
            }
            if (x == '#' && (i == 0 || " \t\n;|&(".indexOf(c.charAt(i - 1)) >= 0)) {
                int e = c.indexOf('\n', i);
                if (e < 0) break;
                i = e - 1;
                continue;
            }
            if (x == '<' && y == '<') {
                if (c.startsWith("<<<", i)) { b.append(' '); i += 2; continue; }
                Matcher m = Pattern.compile("<<(-?)[ \\t]*(?:'(\\w+)'|\"(\\w+)\"|(\\w+))").matcher(c).region(i, c.length());
                if (!m.lookingAt()) { p.unclear = true; return; }
                String word = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
                here.add(new String[] {word, m.group(4) == null ? "quoted" : "", m.group(1)});
                i = m.end() - 1;
                continue;
            }
            if (x == '>') {
                Matcher m = Pattern.compile(">>?\\s*(&\\s*[0-9-]|/dev/null(?![\\w/.]))").matcher(c).region(i, c.length());
                if (m.lookingAt()) { b.append(' '); i = m.end() - 1; continue; }
                p.redirects = true;
                b.append(x);
                if (y == '&' || y == '|') i++;
                continue;
            }
            if (x == '&' && y == '>') continue;
            if (x == '\n') {
                for (String[] h : here) {
                    // Everything up to the closing word is text, not commands.
                    boolean closed = false;
                    while (i + 1 < c.length() && !closed) {
                        int e = c.indexOf('\n', i + 1);
                        if (e < 0) e = c.length();
                        String line = c.substring(i + 1, e);
                        i = e;
                        closed = (h[2].isEmpty() ? line : line.replaceFirst("^\\t+", "")).equals(h[0]);
                        if (!closed && h[1].isEmpty() && (line.contains("$(") || line.contains("`"))) p.unclear = true;
                    }
                    if (!closed) { p.unclear = true; return; }
                }
                here.clear();
            }
            if (";|&\n()".indexOf(x) >= 0) { p.parts.add(b.toString()); b.setLength(0); continue; }
            b.append(x);
        }
        if (dq || !here.isEmpty()) p.unclear = true;
        p.parts.add(b.toString());
    }

    /** The bracket that closes the one at "open", or -1. */
    private static int close(String c, int open) {
        int depth = 0;
        for (int i = open; i < c.length(); i++) {
            char x = c.charAt(i);
            if (x == '\\') { i++; continue; }
            if (x == '\'') { i = c.indexOf('\'', i + 1); if (i < 0) return -1; continue; }
            if (x == '(') depth++;
            if (x == ')' && --depth == 0) return i;
        }
        return -1;
    }

    /** True when a command reaches files outside the workspace, so what it prints may be the user's own. */
    static boolean outside(String cmd) { return OUTSIDE.matcher(cmd.replaceAll("/dev/null(?![\\w/.])", "")).find(); }

    /** Returns a reason to ask the user before running, or null when it can only read, calculate, or write inside the workspace. */
    static String risk(String cmd) {
        if (cmd == null) return null;
        Parsed p = parse(cmd);
        if (p.unclear) return "This command is complex, so please check it.";
        if (UP.matcher(cmd).find()) return "This command leaves the workspace.";
        boolean writes = p.redirects;
        for (String part : p.parts) {
            String s = part.trim();
            while (true) {
                String first = s.split("\\s+", 2)[0];
                if (KEYWORDS.contains(first)) s = s.substring(first.length()).trim();
                else if (first.matches("[a-z_][a-z_0-9]*=.*") && balanced(first)) s = s.substring(first.length()).trim();
                else break;
            }
            if (s.isEmpty() || s.startsWith(">") || s.startsWith("<") || s.matches("(?s)for\\s+[a-z_]\\w*\\s+in\\s.*") || s.matches("[a-z_]\\w*=(\"[^\"]*\"|'[^']*')")) continue;
            String name = s.split("\\s+", 2)[0];
            if (!SAFE.contains(name)) return "This command can delete, move, install, or use the network.";
            if (name.equals("find") && s.matches("(?s).*\\s-(exec|ok|delete|fprint|fls).*")) return "This command can change or delete many files.";
            if (name.equals("tar") && s.matches("(?s).*(--to-|--use-|--check|\\s-I).*")) return "This command can start other programs.";
            if (name.equals("awk")) {
                if (!AWK.matcher(s).find() || s.contains("system") || s.contains("getline") || s.contains("|")) return "This command can start other programs.";
                writes |= s.contains(">");
            }
            writes |= WRITES.contains(name) || name.equals("sort") && s.contains(" -") && s.matches("(?s).*\\s-\\w*o.*") || name.equals("sed") && SED_WRITES.matcher(s).find();
        }
        return writes && outside(cmd) ? "This command can create or replace files outside the workspace." : null;
    }

    private static boolean balanced(String s) { return s.chars().filter(c -> c == '"').count() % 2 == 0 && s.chars().filter(c -> c == '\'').count() % 2 == 0; }

    /** Clamps a requested timeout into a safe range. */
    static int clampTimeout(int seconds) {
        if (seconds <= 0) return DEFAULT_TIMEOUT_S;
        return Math.min(seconds, MAX_TIMEOUT_S);
    }

    /** Tools that act on a visible screen. Opening an app or file also brings up the panel, once the user has allowed it. */
    static boolean needsScreen(String tool) {
        return tool != null && Set.of("tap", "tap_many", "long_press", "type_text", "swipe", "draw", "sketch", "undo", "gesture", "save_drawing", "press", "point", "screenshot", "read_screen").contains(tool);
    }

    /** Truncates command output cleanly so it fits inside a model turn. */
    static String trimOutput(String out) {
        if (out == null) return "";
        if (out.length() <= MAX_OUTPUT_BYTES) return out;
        return out.substring(0, MAX_OUTPUT_BYTES) + "\n...[truncated " + (out.length() - MAX_OUTPUT_BYTES) + " chars]";
    }
}
