package com.phoneagent.app;

public class ServiceListTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] a) {
        String p = "com.phoneagent.app", c = p + ".AgentService", me = p + "/" + c, other = "com.x/com.x.Reader";
        ok(ServiceList.has(me, p, c) && ServiceList.has(other + ":" + p + "/.AgentService", p, c), "the service is found by its long and short name");
        ok(!ServiceList.has(null, p, c) && !ServiceList.has("", p, c) && !ServiceList.has(other, p, c), "a service that is off is not found");
        ok(!ServiceList.has(p + ".fake/" + c, p, c) && !ServiceList.has(p + "/" + c + "2", p, c), "similar names do not count");
        System.exit(failed == 0 ? 0 : 1);
    }
}
