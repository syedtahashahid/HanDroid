package com.phoneagent.app;

/** Android's list of switched-on accessibility services: "package/class", separated by colons. The class may be shortened to ".Name". */
final class ServiceList {
    private ServiceList() {}

    static boolean has(String list, String pkg, String cls) {
        if (list == null) return false;
        for (String e : list.split(":")) {
            int i = e.indexOf('/');
            if (i < 0 || !e.substring(0, i).equals(pkg)) continue;
            String c = e.substring(i + 1);
            if ((c.startsWith(".") ? pkg + c : c).equals(cls)) return true;
        }
        return false;
    }
}
