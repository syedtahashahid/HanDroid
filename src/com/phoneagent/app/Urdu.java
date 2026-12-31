package com.phoneagent.app;

import android.content.Context;
import java.util.HashMap;
import java.util.Map;

/** The menus in Urdu. Anything without a translation stays English. */
final class Urdu {
    private Urdu() {}

    static boolean on(Context c) { return Prefs.of(c).getBoolean("menus_urdu", false); }
    static String of(Context c, String s) { return on(c) ? T.getOrDefault(s, s) : s; }

    private static final Map<String, String> T = new HashMap<>();
    static {
        String[] p = {
            "Settings", "ترتیبات", "AI", "اے آئی", "AI service", "اے آئی سروس", "Backup services", "متبادل سروسز", "Test the models", "ماڈلز کا ٹیسٹ", "Test with a picture", "تصویر کے ساتھ ٹیسٹ",
            "Talking", "بات چیت", "I speak", "میں بولتا/بولتی ہوں", "My voice", "میری آواز", "My words", "میرے الفاظ", "Quick Settings button", "کوئیک سیٹنگز بٹن", "Listen when I open it", "کھولتے ہی سنے",
            "Floating logo", "تیرتا ہوا لوگو", "Menus in Urdu", "مینیو اردو میں", "Safety and control", "حفاظت اور اختیار", "Safety", "حفاظت", "Plan first", "پہلے منصوبہ", "Fast", "تیز",
            "AI for pictures", "تصویروں کے لیے اے آئی", "Screenshot as backup", "اسکرین شاٹ بطور مدد", "Apps it may not open", "وہ ایپس جو نہیں کھول سکتا", "Allowed apps", "اجازت یافتہ ایپس", "Apps for tasks", "کاموں کے لیے ایپس",
            "Still ask before paying and deleting", "ادائیگی اور حذف سے پہلے پھر بھی پوچھے", "Messages and calls per day", "روزانہ پیغامات اور کالز", "Done without asking", "بغیر پوچھے کیے گئے کام",
            "Your things", "آپ کی چیزیں", "Memory", "یادداشت", "Workspace", "ورک اسپیس", "Scheduled tasks", "طے شدہ کام", "Statistics", "اعداد و شمار", "Help", "مدد",
            "Background and access", "پس منظر اور رسائی", "Setup", "سیٹ اپ", "Technical log", "تکنیکی لاگ", "Report a problem", "مسئلہ بتائیں", "Voice", "آواز", "Chats", "گفتگو",
            "Always on", "ہمیشہ آن", "No battery limits", "بیٹری کی پابندی نہیں", "Notifications", "اطلاعات", "Exact times", "درست وقت", "Files and media", "فائلیں اور میڈیا",
            "Contacts", "رابطے", "Phone calls", "فون کالز", "Read notifications", "اطلاعات پڑھنا", "Location", "مقام", "Brightness", "چمک", "For actions in one step", "ایک قدم میں کاموں کے لیے",
            "See and control the screen", "اسکرین دیکھنا اور چلانا", "Hear you", "آپ کو سننا", "Understand speech", "بات سمجھنا", "Learn your voice", "آپ کی آواز سیکھنا", "Connect the AI", "اے آئی جوڑیں", "Stay ready in the background", "پس منظر میں تیار رہنا",
            "Open accessibility settings", "ایکسیسبلٹی سیٹنگز کھولیں", "Allow microphone", "مائیکروفون کی اجازت دیں", "Get it from the Play Store", "پلے اسٹور سے لیں", "Record my voice", "میری آواز ریکارڈ کریں", "Add key", "کی شامل کریں", "Show them", "دکھائیں",
            "Allow auto launch", "آٹو لانچ کی اجازت دیں", "Open Settings", "سیٹنگز کھولیں", "Open App info", "ایپ کی معلومات کھولیں", "Allow", "اجازت دیں", "Cancel", "منسوخ", "Delete", "حذف کریں", "Rename", "نام بدلیں", "Run", "چلائیں", "Stop", "روکیں", "Continue", "جاری رکھیں",
            "Remove", "ہٹائیں", "End", "ختم کریں", "Send", "بھیجیں", "Reply", "جواب دیں", "Done", "ہو گیا", "Type", "لکھیں", "Record", "ریکارڈ", "Record again", "دوبارہ ریکارڈ کریں", "Try it", "آزمائیں", "Clear", "صاف کریں", "Clear the list", "فہرست صاف کریں", "Clear statistics", "اعداد و شمار صاف کریں",
            "Finish setup", "سیٹ اپ مکمل کریں", "Start using Handroid", "ہینڈرائیڈ استعمال کریں", "Continue with typing only", "صرف لکھ کر جاری رکھیں", "Preferences", "ترجیحات", "Learned tasks", "سیکھے ہوئے کام", "Add a preference", "ترجیح شامل کریں", "Forget all learned tasks", "سب سیکھے ہوئے کام بھلا دیں",
            "Add a scheduled task", "طے شدہ کام شامل کریں", "Allow notifications", "اطلاعات کی اجازت دیں", "When something happens", "جب کچھ ہو", "By model", "ماڈل کے لحاظ سے", "Latest replies", "تازہ جوابات", "1. Speech models", "1. آواز کے ماڈل", "2. Your voice", "2. آپ کی آواز", "3. Options", "3. اختیارات",
            "Only listen to me", "صرف میری سنے", "How strict", "کتنا سخت", "Delete my voice sample", "میری آواز کا نمونہ حذف کریں", "Run workspace self-test", "ورک اسپیس کا ٹیسٹ چلائیں", "Clear workspace files", "ورک اسپیس کی فائلیں صاف کریں",
            "What should I do on your phone?", "میں آپ کے فون پر کیا کروں؟", "Tap the microphone and talk, or type. Touch the screen at any time to take over.", "مائیکروفون دبا کر بولیں یا لکھیں۔ خود سنبھالنے کے لیے کسی بھی وقت اسکرین کو چھوئیں۔", "Type a task", "کام لکھیں"};
        for (int i = 0; i < p.length; i += 2) T.put(p[i], p[i + 1]);
    }
}
