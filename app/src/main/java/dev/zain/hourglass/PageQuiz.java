package dev.zain.hourglass;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fill-the-gap questions made from a note: a sentence that has a **bold** term or `code` in it,
 * with that term blanked out; the options are it and three other terms of the same kind from
 * the same note. Works on any note, including new ones, with no hand-written questions.
 */
final class PageQuiz {
    private static final class P {
        static final Pattern TERM = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`");
    }

    private record Unit(String heading, String text) {}

    private record Term(String raw, String plain, boolean code) {}

    private final List<Unit> units = new ArrayList<>();
    private final List<Term> pool = new ArrayList<>();
    private final Random rng = new Random();

    PageQuiz(String md) {
        md = md.replaceFirst("(?s)\\A---\\n.*?\\n---\\n", "");
        String heading = "";
        StringBuilder para = new StringBuilder();
        boolean inCode = false;
        for (String line : md.split("\n")) {
            if (line.startsWith("```")) { inCode = !inCode; flush(heading, para); continue; }
            if (inCode || line.startsWith("|")) continue;
            if (line.matches("#{1,4} .*")) { flush(heading, para); heading = line.replaceFirst("#+ ", ""); continue; }
            if (line.isBlank() || line.trim().matches("([-*]|\\d+\\.) .*")) flush(heading, para);
            if (!line.isBlank()) para.append(para.length() > 0 ? " " : "").append(line.trim().replaceFirst("^([-*]|\\d+\\.) ", ""));
        }
        flush(heading, para);
        Set<String> seen = new LinkedHashSet<>();
        for (Unit u : units) {
            Matcher m = P.TERM.matcher(u.text());
            while (m.find()) {
                Term t = term(m);
                if (good(t) && seen.add(t.plain().toLowerCase())) pool.add(t);
            }
        }
    }

    private void flush(String heading, StringBuilder para) {
        String s = para.toString().trim();
        para.setLength(0);
        if (s.length() >= 30 && s.length() <= 320 && P.TERM.matcher(s).find()) units.add(new Unit(heading, s));
    }

    /** A blankable term: short (a name, not a phrase), and not a bold lead-in like "**Shrink rule.**". */
    private static boolean good(Term t) {
        String p = t.plain().trim();
        return p.length() >= (t.code() ? 2 : 4) && p.length() <= 40 && p.split("\\s+").length <= 4 && !p.matches(".*[.:!?]$");
    }

    private static Term term(Matcher m) {
        return m.group(1) != null ? new Term(m.group(), m.group(1), false) : new Term(m.group(), m.group(2), true);
    }

    /** Enough material to ask about? */
    boolean usable() {
        return !units.isEmpty() && pool.size() >= 4;
    }

    /** A random gap question, or null if this note can't make one. */
    Cards.Card next() {
        if (!usable()) return null;
        for (int attempt = 0; attempt < 20; attempt++) {
            Unit u = units.get(rng.nextInt(units.size()));
            List<Term> here = new ArrayList<>();
            Matcher m = P.TERM.matcher(u.text());
            while (m.find()) here.add(term(m));
            Term answer = here.get(rng.nextInt(here.size()));
            if (!good(answer)) continue;

            // distractors: other terms from the note, same kind (code vs bold) first
            List<Term> others = new ArrayList<>();
            for (Term t : pool) if (!t.plain().equalsIgnoreCase(answer.plain()) && t.code() == answer.code()) others.add(t);
            Collections.shuffle(others, rng);
            if (others.size() < 3) {
                for (Term t : pool) if (!t.plain().equalsIgnoreCase(answer.plain()) && !others.contains(t)) others.add(t);
            }
            if (others.size() < 3) continue;

            List<String> options = new ArrayList<>();
            options.add(answer.raw());
            for (int i = 0; i < 3; i++) options.add(others.get(i).raw());
            Collections.shuffle(options, rng);
            int at = u.text().indexOf(answer.raw());
            String q = u.text().substring(0, at) + "_____" + u.text().substring(at + answer.raw().length());
            String topic = u.heading().isEmpty() ? "this page" : u.heading();
            return new Cards.Card(topic, q, answer.raw(), options, "");
        }
        return null;
    }
}
