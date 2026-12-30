package com.phoneagent.app;

import java.util.Locale;
import java.util.regex.Pattern;

/** Safety rules for shell commands run in the app's native workspace. No Android imports, so it can be tested offline. */
final class ShellGuard {
    static final int MAX_CMD_CHARS = 8000;
    static final int MAX_OUTPUT_BYTES = 16000;
    static final int DEFAULT_TIMEOUT_S = 30;
    static final int MAX_TIMEOUT_S = 120;

    private static final Pattern BLOCKED = Pattern.compile(
        "(^|[;&|`(]\\s*)(su|sudo|reboot|shutdown|poweroff|halt|mkfs(\\.\\w+)?|fdisk|parted|format|mount|umount|insmod|rmmod|modprobe|setenforce|iptables|pm\\s+uninstall|am\\s+force-stop)\\b"
        + "|rm\\s+-[a-zA-Z]*r[a-zA-Z]*f?\\s+(/|/system|/data|/sdcard/?\\s*$|\\*)"
        + "|dd\\s+.*of=/dev/"
        + "|:[(][)][{]:\\|:&[}];:"
        + "|>/dev/(block|sda|mmcblk)"
    );

    private static final Pattern RISKY = Pattern.compile(
        "(^|[;&|`(]\\s*)(rm|mv|chmod|chown|curl|wget|nc|netcat|ssh|scp|pip3?|apt|pkg)\\b"
        + "|>\\s*/"
    );

    private ShellGuard() {}

    /** Returns a reason to refuse the command outright, or null if it is allowed to run (possibly after asking). */
    static String blocked(String cmd) {
        if (cmd == null || cmd.isBlank()) return "Empty command.";
        if (cmd.length() > MAX_CMD_CHARS) return "Command is too long (max " + MAX_CMD_CHARS + " characters).";
        String lower = cmd.toLowerCase(Locale.ROOT);
        if (BLOCKED.matcher(lower).find()) return "Blocked dangerous command.";
        return null;
    }

    /** Returns a reason to ask the user before running, or null if it can run silently inside the workspace. */
    static String risk(String cmd) {
        if (cmd == null) return null;
        String lower = cmd.toLowerCase(Locale.ROOT);
        if (RISKY.matcher(lower).find()) return "Command can delete, move, install, or use the network.";
        return null;
    }

    /** Clamps a requested timeout into a safe range. */
    static int clampTimeout(int seconds) {
        if (seconds <= 0) return DEFAULT_TIMEOUT_S;
        return Math.min(seconds, MAX_TIMEOUT_S);
    }

    /** True if a tool controls apps/screen and should transition a typed chat into the floating widget. */
    static boolean needsWidget(String toolName) {
        if (toolName == null) return false;
        switch (toolName) {
            case "tap": case "tap_many": case "long_press": case "type_text":
            case "swipe": case "draw": case "press": case "open_app":
            case "open_file": case "point": return true;
            default: return false;
        }
    }

    /** Truncates command output cleanly so it fits inside a model turn. */
    static String trimOutput(String out) {
        if (out == null) return "";
        if (out.length() <= MAX_OUTPUT_BYTES) return out;
        return out.substring(0, MAX_OUTPUT_BYTES) + "\n...[truncated " + (out.length() - MAX_OUTPUT_BYTES) + " chars]";
    }
}
