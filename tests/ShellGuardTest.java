package com.phoneagent.app;

public class ShellGuardTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] args) {
        ok(ShellGuard.blocked("echo hello") == null, "safe echo allowed");
        ok(ShellGuard.blocked("ls -la && cat notes.txt") == null, "safe ls/cat allowed");
        ok(ShellGuard.blocked("python3 script.py") == null, "python script allowed");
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
        ok(ShellGuard.needsWidget("tap") && ShellGuard.needsWidget("open_app") && ShellGuard.needsWidget("swipe"), "app tools trigger widget");
        ok(!ShellGuard.needsWidget("run_shell") && !ShellGuard.needsWidget("workspace_status") && !ShellGuard.needsWidget("read_file"), "workspace/chat tools stay in chat");
        System.exit(failed == 0 ? 0 : 1);
    }
}
