package com.phoneagent.app;

import java.io.File;
import java.nio.file.Files;

public class FileNamesTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] a) throws Exception {
        File r = Files.createTempDirectory("store").toFile();
        ok(new File(r.getCanonicalFile(), "Download/a.pdf").equals(FileNames.inside(r, "Download/a.pdf")), "short paths are found in the user's storage");
        ok(FileNames.inside(r, r.getPath() + "/DCIM/x.jpg") != null, "full paths work too");
        ok(FileNames.inside(r, "../../etc/passwd") == null && FileNames.inside(r, "Download/../..") == null, "paths cannot leave the user's storage");
        ok(FileNames.inside(r, "") == null, "the whole storage is never a target");
        ok(FileNames.inside(r, "Android/data/com.app/x") == null && FileNames.inside(r, "Android/media/com.whatsapp/x.jpg") != null, "private app folders are closed, shared media is open");
        File out = Files.createTempDirectory("other").toFile();
        Files.createSymbolicLink(new File(r, "link").toPath(), out.toPath());
        ok(FileNames.inside(r, "link/x") == null, "a link cannot lead outside");
        ok(FileNames.kind("IMG.JPG").equals("photo") && FileNames.kind("cv.pdf").equals("document") && FileNames.kind("app.apk").equals("installer"), "kinds of files");
        ok(FileNames.matches("Download/My CV 2026.pdf", "cv 2026") && !FileNames.matches("Download/a.pdf", "cv"), "all words must match");
        System.exit(failed == 0 ? 0 : 1);
    }
}
