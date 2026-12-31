package com.phoneagent.app;

import java.net.InetAddress;
import java.util.List;

public class ReliableTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] a) throws Exception {
        Stuck s = new Stuck();
        s.note("run_python", "exit=1\nline 3\nTypeError: x 12"); s.note("run_python", "exit=1\nline 9\nTypeError: x 13");
        ok(s.stop("run_shell") == null, "two failures may go on");
        s.note("run_python", "exit=1\nTypeError: x 14");
        ok(s.stop("run_shell") != null && s.stop("ask_user") == null && s.stop("finish") == null, "after three of a kind only asking or finishing is left");
        ok(!s.hopeless() && s.stop("tap") != null && s.stop("open_app") != null && s.hopeless(), "ignoring it ends the task");
        s.reset(); ok(s.stop("run_python") == null && !s.hopeless(), "the user's answer resets it");
        for (int i = 0; i < 4; i++) { s.note("run_shell", "exit=1\nother " + (char) ('a' + i)); }
        s.note("run_shell", "exit=0\nfine"); s.note("run_shell", "exit=1\nz"); ok(s.stop("tap") == null, "a success clears the count");
        for (int i = 0; i < 4; i++) s.note("run_shell", "exit=1\nmore " + (char) ('a' + i));
        ok(s.stop("tap") != null, "five different failures stop it too");
        ok(Stuck.failed("run_python", "exit=0\nBROKEN a.pdf: it is empty") && !Stuck.failed("run_python", "Refused by the user") && !Stuck.failed("read_file", "Content of a.txt"), "knows failures");
        s.reset(); for (int i = 0; i < 4; i++) s.again();
        ok(s.stop("tap") != null && s.stop("finish") == null && s.stop("run_python") == null && s.stop("tap") == null, "useless repeats: something else may go on");
        for (int k = 0; k < 2; k++) { for (int i = 0; i < 4; i++) s.again(); s.stop("open_app"); }
        for (int i = 0; i < 4; i++) s.again();
        ok(s.stop("open_app") != null && s.stop("tap") != null && s.stop("tap") != null && s.hopeless(), "going round again ends the task");
        s.progress(); s.reset(); s.note("run_shell", "exit=1\ncat: x: Permission denied"); ok(s.stop("open_app") == null, "one refusal may be a mistake");
        s.note("read_file", "Refused: the private folders of apps are off limits."); ok(s.stop("open_app") != null && s.stop("finish") == null, "no way around a protection");
        ok(FileNames.made("mkdir -p /sdcard/Download/LongTest").equals("Download/LongTest") && FileNames.made("mkdir -p \"/sdcard/Download/My Trip\" && ls").equals("Download/My Trip") && FileNames.made("mkdir x").isEmpty(), "folder made by the shell");
        ok(FileNames.named("save it in download/Trip please").equals("Download/Trip") && FileNames.named("no folder").isEmpty(), "folder named by the user");
        s.reset(); for (int i = 0; i < 9; i++) s.note("tap", "Not done: the screen changed"); ok(s.stop("tap") == null, "screen steps are not counted");
        String h = "<a rel=\"nofollow\" class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fa.org%2Fx%3Fy%3D1&amp;rut=9\">The <b>A</b> &amp; B</a><a class=\"result__snippet\" href=\"x\">About &#x27;A&#39;</a>"
            + "<a class=\"result__a\" href=\"https://duckduckgo.com/y.js?ad=1\">Ad</a><a class=\"result__a\" href=\"https://b.org/\">B</a>";
        List<String[]> r = WebText.results(h, 5);
        ok(r.size() == 2 && r.get(0)[0].equals("https://a.org/x?y=1") && r.get(0)[1].equals("The A & B") && r.get(0)[2].equals("About 'A'") && r.get(1)[2].isEmpty(), "search results without advertisements");
        ok(WebText.text("<head><title>t</title></head><script>x<y</script><p>One&nbsp;two</p><ul><li>a<li>b</ul>").equals("One two\n- a- b"), "page text");
        ok(WebText.links("see https://a.org/b. and http://c.org").equals(List.of("https://a.org/b", "http://c.org")), "links the user gave");
        ok(WebText.ordinary("https://a.org/x") && !WebText.ordinary("http://a.org") && !WebText.ordinary("https://u:p@a.org") && !WebText.ordinary("https://a.org:8443/") && !WebText.ordinary("file:///x"), "only ordinary addresses");
        for (String l : new String[] {"127.0.0.1", "192.168.1.1", "10.0.0.1", "172.16.0.1", "169.254.1.1", "100.64.0.1", "0.0.0.0", "::1", "fe80::1", "fd00::1"}) ok(WebText.local(InetAddress.getByName(l)), "local address " + l);
        ok(!WebText.local(InetAddress.getByName("8.8.8.8")), "public address");
        ok(FileNames.result("a.pdf") && FileNames.result("b.CSV") && FileNames.result("c.xlsx") && FileNames.result("d.png") && !FileNames.result("make.py") && !FileNames.result("run.sh") && !FileNames.result(".x.pdf"), "results are shown, scripts are not");
        ok(FileNames.between(5, 10, 20) == 10 && FileNames.between(25, 10, 20) == 20 && FileNames.between(15, 10, 20) == 15 && FileNames.between(5, 10, 0) == 10, "the logo stays on the screen");
        System.exit(failed == 0 ? 0 : 1);
    }
}
