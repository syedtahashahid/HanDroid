package com.phoneagent.app;

public class RomanTest {
    static int failed;
    static void is(String in, String want) { String got = Roman.write(in); boolean c = got.equals(want); System.out.println((c ? "pass " : "FAIL ") + want + (c ? "" : " <- " + got)); if (!c) failed++; }

    public static void main(String[] a) {
        is("व्हाट्सएप खोलो और अली को मैसेज भेजो", "WhatsApp kholo aur ali ko message bhejo");
        is("कल सुबह सात बजे का अलार्म लगा दो।", "kal subah saat baje ka alarm laga do.");
        is("मुझे गाना सुनना है", "mujhe gana sunna hai");
        is("ठीक काम", "theek kaam");
        is("निकालना", "nikalna");
        is("नमक, चमक", "namak, chamak");
        is("YouTube पर नई video चलाओ", "YouTube par nai video chalao");
        is("Open the camera", "Open the camera");
        is("ज़मीन", "zamin");
        boolean ok = Speech.language("Theek hai, main khol raha hoon", Roman.MIXED).equals("hi-IN") && Speech.language("Opening the clock now", Roman.MIXED).equals("en-US");
        System.out.println((ok ? "pass" : "FAIL") + " Roman Urdu gets an Urdu-sounding voice, English an English one");
        System.exit(failed == 0 && ok ? 0 : 1);
    }
}
