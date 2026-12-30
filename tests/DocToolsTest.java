package com.phoneagent.app;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class DocToolsTest {
    static int failed;
    static void ok(boolean c, String what) { System.out.println((c ? "pass " : "FAIL ") + what); if (!c) failed++; }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("doctools").toFile();
        File csv = new File(dir, "orders.csv");
        Files.writeString(csv.toPath(), "id,item,status\n1,Phone,shipped\n2,Cable,pending\n3,Case,shipped\n");
        String sum = DocTools.csvSummary(csv, 2);
        ok(sum.contains("rows=4") && sum.contains("header=id,item,status"), "csvSummary counts rows and header");

        File outCsv = new File(dir, "shipped.csv");
        String filt = DocTools.csvFilter(csv, "shipped", outCsv);
        ok(filt.contains("Wrote 2 matching rows") && Files.readString(outCsv.toPath()).contains("Case"), "csvFilter writes matching rows");

        File note = new File(dir, "note.txt");
        Files.writeString(note.toPath(), "hello world hello");
        File note2 = new File(dir, "note2.txt");
        String rep = DocTools.textReplace(note, "hello", "hi", note2);
        ok(rep.contains("Replaced 2") && "hi world hi".equals(Files.readString(note2.toPath())), "textReplace replaces all");

        File docx = new File(dir, "sample.docx");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(docx))) {
            z.putNextEntry(new ZipEntry("word/document.xml"));
            z.write("<w:document><w:body><w:p><w:r><w:t>Hello &amp; Welcome</w:t></w:r></w:p><w:p><w:r><w:t>Second line</w:t></w:r></w:p></w:body></w:document>".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        ok(DocTools.zipList(docx).contains("word/document.xml"), "zipList lists entries");
        String docText = DocTools.docxText(docx);
        ok(docText.contains("Hello & Welcome") && docText.contains("Second line"), "docxText extracts paragraphs");
        File made = new File(dir, "sub/new.csv");
        ok(DocTools.writeText(made, "a,b\n1,\"it's\"\n").contains("2 lines") && Files.readString(made.toPath()).endsWith("\"it's\"\n"), "writeText keeps quotes and makes folders");
        System.exit(failed == 0 ? 0 : 1);
    }
}
