package com.phoneagent.app;

public class GateTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }
    public static void main(String[] a) {
        ok(Gate.risk("Send", "", false) != null, "Send asks");
        ok(Gate.risk("Restart", "", false) != null, "restarting the phone asks");
        ok(Gate.risk("#btn_send", "", false) != null, "id btn_send asks");
        ok(Gate.risk("#sendButton", "", false) != null, "camelCase id asks");
        ok(Gate.risk("PLACE ORDER", "", false) != null, "uppercase asks");
        ok(Gate.risk("", "open menu", false) == null, "unnamed control with a harmless reason proceeds");
        ok(Gate.risk("", "send the message", false) != null, "unnamed control that sends asks");
        ok(Gate.risk(null, null, false) == null, "missing texts are handled");
        for (String w : new String[] {"Clear", "Confirm", "Reply", "My orders", "Discard"}) ok(Gate.risk(w, "", false) == null, "everyday word proceeds: " + w);
        for (String w : new String[] {"Place your order", "Clear all", "Clear data"}) ok(Gate.risk(w, "", false) != null, "serious wording asks: " + w);
        ok(Gate.risk("OK", "delete the photo", false) != null, "risky reason asks");
        ok(Gate.risk("Alarm", "open alarms", true) != null, "model flag asks");
        ok(Gate.risk("بھیجیں", "", false) != null, "Urdu send asks");
        ok(Gate.risk("Alarm", "open the alarm tab", false) == null, "Alarm proceeds");
        ok(Gate.risk("Calendar", "", false) == null, "Calendar is not 'call'");
        ok(Gate.blockedPackage("com.android.settings"), "settings blocked");
        ok(Gate.blockedPackage("com.google.android.permissioncontroller"), "permissions blocked");
        ok(Gate.blockedPackage("com.google.android.packageinstaller"), "installer blocked");
        ok(Gate.blockedPackage(null), "unknown package blocked");
        ok(Gate.blockedPackage("com.oplus.securitypermission"), "OnePlus permission box blocked");
        ok(Gate.unasked("com.google.android.apps.docs", "list the files in LongTest") && !Gate.unasked("com.google.android.apps.docs", "find my CV in Google Drive")
            && !Gate.unasked("com.google.android.apps.docs.editors.docs", "write a letter") && !Gate.unasked("com.google.android.keep", "note"), "cloud files only when asked");
        ok(!Gate.blockedPackage("com.google.android.deskclock"), "clock allowed");
        ok(Gate.px(0, 1080) == 0 && Gate.px(500, 1080) == 540 && Gate.px(999, 1080) == 1079 && Gate.px(1000, 1080) == 1079, "coordinates");
        for (String m : new String[] {"com.hbl.android.hblmobilebanking HBL Mobile", "com.nayapay.app NayaPay", "com.sadapay.app SadaPay",
            "com.techlogix.mobilinkcustomer JazzCash", "x.y JazzCash", "com.binance.dev Binance", "com.paypal.android.p2pmobile PayPal", "invo8.meezan.mb Meezan"})
            ok(Gate.moneyApp(m), "money app off limits: " + m);
        ok(!Gate.moneyApp("com.coloros.alarmclock Clock") && !Gate.moneyApp("com.whatsapp WhatsApp"), "ordinary apps allowed");
        ok(Provider.NVIDIA.accepts("nvapi-x") && !Provider.GEMINI.accepts("nvapi-x") && !Provider.DEEPSEEK.accepts("nvapi-x"), "NVIDIA key goes only to NVIDIA");
        ok(!Provider.NVIDIA.accepts("AIzaX") && Provider.GEMINI.accepts("AIzaX"), "Google key not sent to NVIDIA");
        ok(!Provider.DEEPSEEK.accepts("AIzaX") && !Provider.GEMINI.accepts("sk-x") && Provider.DEEPSEEK.accepts("sk-x"), "Google and DeepSeek keys not swapped");
        for (String w : new String[] {"Payments", "Purchases", "Deleting", "Enviar", "Löschen", "Supprimer", "भेजें", "حذف", "Bhejo"})
            ok(Gate.risk(w, "", false) != null, "asks: " + w);
        for (String w : new String[] {"Calendar", "Search", "Postcard", "Alarm", "Silent mode", "Notebook", "Sharepoint"})
            ok(Gate.risk(w, "", false) == null, "proceeds: " + w);
        ok(Gate.readable("com.android.settings") && !Gate.readable("com.android.packageinstaller") && !Gate.readable("com.google.android.permissioncontroller"), "only plain settings may be read");
        ok(Gate.blockedPackage("com.oplus.wirelesssettings"), "OnePlus settings blocked");
        ok(Gate.risk("Alarm", "Open the tab in order to see alarms", false) == null, "'in order to' is not an order");
        boolean threw = false;
        try { Gate.px(1200, 1080); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "out-of-range rejected");
        System.exit(failed == 0 ? 0 : 1);
    }
}
