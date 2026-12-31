package com.phoneagent.app;

public class ShellGuardTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] args) {
        ok(ShellGuard.blocked("echo hello") == null, "safe echo allowed");
        ok(ShellGuard.blocked("ls -la && cat notes.txt") == null, "safe ls/cat allowed");
        ok(ShellGuard.blocked("python3 script.py") == null, "python script allowed");
        ok(ShellGuard.blocked("pm install -r /sdcard/Download/x.apk") != null && ShellGuard.blocked("cd /sdcard; cmd package install x.apk") != null, "apps are never installed from the shell");
        ok(ShellGuard.blocked("") != null, "empty command blocked");
        ok(ShellGuard.blocked("su -c id") != null, "su blocked");
        ok(ShellGuard.blocked("reboot") != null, "reboot blocked");
        ok(ShellGuard.blocked("rm -rf /") != null, "rm -rf / blocked");
        ok(ShellGuard.blocked("rm -rf /system") != null, "rm -rf /system blocked");
        ok(ShellGuard.blocked("dd if=/dev/zero of=/dev/block/sda") != null, "dd to block device blocked");
        ok(ShellGuard.risk("ls -la") == null, "ls not risky");
        ok(ShellGuard.risk("rm old.txt") != null, "rm asks");
        ok(ShellGuard.risk("curl https://example.com") != null, "curl asks");
        ok(ShellGuard.risk("pip install pandas") != null, "pip asks");
        ok(ShellGuard.clampTimeout(0) == ShellGuard.DEFAULT_TIMEOUT_S, "default timeout");
        ok(ShellGuard.clampTimeout(999) == ShellGuard.MAX_TIMEOUT_S, "max timeout clamped");
        String longOut = "x".repeat(ShellGuard.MAX_OUTPUT_BYTES + 50);
        ok(ShellGuard.trimOutput(longOut).contains("truncated 50 chars"), "long output trimmed");
        ok("nvidia/nemotron-3-ultra-550b-a55b".equals(Provider.NVIDIA.modelFor(Provider.Job.CONTROL)), "NVIDIA control model");
        ok("thinkingmachines/inkling-2-small".equals(Provider.NVIDIA.modelFor(Provider.Job.CODE)), "NVIDIA code model");
        ok("qwen/qwen4-35b-a3b".equals(Provider.NVIDIA.modelFor(Provider.Job.DOCUMENT)), "NVIDIA doc model");
        ok("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning".equals(Provider.NVIDIA.modelFor(Provider.Job.AUDIO)), "NVIDIA audio model");
        ok(Provider.GEMINI.modelFor(Provider.Job.CODE) == null, "Gemini returns null for job routing");
        ok(ShellGuard.needsScreen("tap") && ShellGuard.needsScreen("swipe") && ShellGuard.needsScreen("press"), "screen tools need the panel");
        ok(!ShellGuard.needsScreen("run_shell") && !ShellGuard.needsScreen("doc_tool") && !ShellGuard.needsScreen("find_files"), "file and shell tools stay in the chat");
        for (String c : new String[] {"wc -l a.csv", "awk -F, 'NR>1 {s+=$3} END {print s/NR}' a.csv", "sort -t, -k2 a.csv | head -5 > top.csv",
            "for i in $(seq 1 5); do echo \"row,$i\" >> b.csv; done", "cat > note.txt <<'EOF'\nIt's a list: rm, curl; $(x)\nEOF\ncat note.txt", "echo '2+3*4' | bc",
            "x=5; echo $((x*2))", "grep -c done a.txt 2>/dev/null || true", "ls -la /sdcard/Download 2>&1 | head", "sed 's/a/b/g' a.txt > c.txt",
            "if [ -f a.csv ]; then cat a.csv; fi", "# don't stop\nls"}) ok(ShellGuard.risk(c) == null, "runs without asking: " + c.split("\n")[0]);
        for (String c : new String[] {"python3 -c \"import os; os.remove('/sdcard/a.jpg')\"", "find /sdcard/DCIM -type f -delete", "find . -exec rm {} +", "busybox wget http://x",
            "cd shared\nrm -r DCIM", "sh -c 'rm -r DCIM'", "cp a.txt /sdcard/Download/b.txt", "echo x > /sdcard/a.txt", "echo x >storage/Download/a.txt", "cat a | xargs rm",
            "echo $(rm a)", "echo \"$(rm a)\"", "echo `rm a`", "echo '<<E'\nrm a\nE", "# '\nrm a\n# '", "echo $'\\'' ; rm a #'", "cat <<E\n$(rm a)\nE",
            "awk 'BEGIN{system(\"rm a\")}'", "awk 'BEGIN{print \"x\" | \"sh\"}'", "awk '{print > \"/sdcard/a\"}' b", "awk -f evil.awk", "p='x'; awk \"$p\" a",
            "sed -i 's/a/b/' /sdcard/a.txt", "cp a \"$SDCARD/b\"", "cd /sdcard; echo x > a", "cp ../../x .", "\\rm a", "\"r\"m a", "ls(){ rm a; }; ls", "PATH=. ls", "(rm a)",
            "true & rm a", "echo 'open", "cat a >& /sdcard/b", "eval ls", "curl http://x", "if true; then rm a; fi", "echo \\\nx; rm b", "echo x > /dev/null/../../sdcard/a"})
            ok(ShellGuard.risk(c) != null, "asks first: " + c.replace("\n", " / "));
        ok(ShellGuard.outside("cat /sdcard/a.txt") && ShellGuard.outside("cat \"$DOWNLOADS/a\"") && !ShellGuard.outside("cat a.txt 2>/dev/null"), "knows when a command reads the user's files");
        ok(ShellGuard.blocked("cat /data/data/com.phoneagent.app/shared_prefs/x.xml") != null, "private app folders are refused");
        System.exit(failed == 0 ? 0 : 1);
    }
}
