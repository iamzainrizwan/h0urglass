package dev.zain.hourglass;

import android.text.Html;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A Word .docx as markdown: headings from Heading styles, list paragraphs as bullets, bold runs
 * as **bold** (so a student's own bolding feeds the reading check, same as in markdown notes).
 */
final class Docx {
    private static final class P {
        static final Pattern PARA = Pattern.compile("<w:p[ >].*?</w:p>", Pattern.DOTALL);
        static final Pattern RUN = Pattern.compile("<w:r[ >].*?</w:r>", Pattern.DOTALL);
        static final Pattern TEXT = Pattern.compile("<w:t(?: [^>]*)?>(.*?)</w:t>", Pattern.DOTALL);
        static final Pattern HEADING = Pattern.compile("<w:pStyle w:val=\"(?:Heading|heading|Title)(\\d?)\"");
    }

    static String toMarkdown(File f) {
        try {
            String xml = null;
            try (ZipInputStream zip = new ZipInputStream(new FileInputStream(f))) {
                for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                    if (e.getName().equals("word/document.xml")) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        Ui.copy(zip, out);
                        xml = out.toString("UTF-8");
                        break;
                    }
                }
            }
            if (xml == null) return "# couldn't read this document";
            StringBuilder md = new StringBuilder();
            Matcher pm = P.PARA.matcher(xml);
            while (pm.find()) {
                String p = pm.group();
                StringBuilder line = new StringBuilder();
                Matcher rm = P.RUN.matcher(p);
                while (rm.find()) {
                    String r = rm.group();
                    StringBuilder t = new StringBuilder();
                    Matcher tm = P.TEXT.matcher(r);
                    while (tm.find()) t.append(tm.group(1));
                    if (t.length() == 0) continue;
                    String text = Html.fromHtml(t.toString(), Html.FROM_HTML_MODE_LEGACY).toString();
                    boolean bold = r.contains("<w:b/>") || r.contains("<w:b w:val=\"1\"/>") || r.contains("<w:b w:val=\"true\"/>");
                    line.append(bold && !text.isBlank() ? "**" + text.trim() + "** " : text);
                }
                String s = line.toString().replace("** **", " ").trim();
                if (s.isEmpty()) { md.append('\n'); continue; }
                Matcher hm = P.HEADING.matcher(p);
                if (hm.find()) {
                    int level = hm.group(1).isEmpty() ? 1 : Math.min(3, Integer.parseInt(hm.group(1)));
                    md.append("#".repeat(level)).append(' ').append(s.replace("**", "")).append("\n\n");
                } else if (p.contains("<w:numPr>")) {
                    md.append("- ").append(s).append('\n');
                } else {
                    md.append(s).append("\n\n");
                }
            }
            return md.toString();
        } catch (Exception e) {
            Crash.note("docx", e);
            return "# couldn't read this document";
        }
    }

    private Docx() {}
}
