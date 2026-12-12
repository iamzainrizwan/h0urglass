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
 * Fill-the-gap questions made from any note: a sentence with a key term blanked out, the term
 * among three others of the same kind from the same note. Key terms, in order of preference:
 * what the writer marked (**bold**, `code`), then years and dates, numbers with units, and
 * named things (capitalised phrases mid-sentence: Milgram, Treaty of Versailles). So plain notes
 * from a history or psychology student work as well as marked-up ones.
 */
final class PageQuiz {
    private static final class P {
        static final Pattern MARKED = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`");
        static final Pattern YEAR = Pattern.compile("\\b(1[5-9]\\d\\d|20\\d\\d)s?\\b");
        static final Pattern NUMBER = Pattern.compile("\\b\\d+(?:[.,]\\d+)?\\s?(?:%|percent|per cent|million|billion|thousand|hundred|years|months|weeks|days|hours|kg|km|mph)\\b");
        static final Pattern NAME = Pattern.compile("\\b[A-Z][a-zA-Z'’\\-]+(?:\\s+(?:of|the|de|la|von|van|and|for|du|der)?\\s*[A-Z][a-zA-Z'’\\-]+)*");
    }

    /** Capitalised words that start sentences or are too common to be worth asking about. */
    private static final Set<String> COMMON = Set.of("The", "This", "That", "These", "Those", "However", "In", "It", "He", "She",
            "They", "We", "I", "A", "An", "But", "And", "If", "When", "While", "After", "Before", "During", "Although", "For",
            "From", "On", "At", "By", "As", "There", "Their", "His", "Her", "Its", "Our", "Some", "Many", "Most", "Each", "One",
            "Two", "Also", "Then", "Thus", "So", "Because", "What", "Why", "How", "Who", "Which", "Where", "Note", "See", "Yes",
            "No", "Not", "With", "Without", "Both", "All", "Any", "Other", "Such", "First", "Second", "Third", "Finally", "Example");

    private record Unit(String heading, String text) {}

    /** kind: b bold, c code, y year, n number, p name. raw is what's in the text (with markup). */
    private record Term(String raw, String plain, char kind, int start) {}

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
            if (inCode || line.startsWith("|") || line.trim().startsWith("![")) continue;
            if (line.matches("#{1,4} .*")) { flush(heading, para); heading = line.replaceFirst("#+ ", ""); continue; }
            if (line.isBlank() || line.trim().matches("([-*]|\\d+\\.) .*")) flush(heading, para);
            if (!line.isBlank()) para.append(para.length() > 0 ? " " : "").append(line.trim().replaceFirst("^([-*]|\\d+\\.) ", ""));
        }
        flush(heading, para);
        Set<String> seen = new LinkedHashSet<>();
        for (Unit u : units) for (Term t : terms(u.text())) if (seen.add(t.kind() + t.plain().toLowerCase())) pool.add(t);
    }

    private void flush(String heading, StringBuilder para) {
        String s = para.toString().trim();
        para.setLength(0);
        if (s.length() >= 30 && s.length() <= 320 && !terms(s).isEmpty()) units.add(new Unit(heading, s));
    }

    /** Blankable terms in a sentence; marked ones first, the heuristics only where nothing's marked over them. */
    private static List<Term> terms(String s) {
        List<Term> out = new ArrayList<>();
        boolean[] taken = new boolean[s.length() + 1];
        Matcher m = P.MARKED.matcher(s);
        while (m.find()) {
            Term t = m.group(1) != null ? new Term(m.group(), m.group(1), 'b', m.start()) : new Term(m.group(), m.group(2), 'c', m.start());
            for (int i = m.start(); i < m.end(); i++) taken[i] = true;
            if (good(t)) out.add(t);
        }
        add(out, taken, s, P.YEAR, 'y');
        add(out, taken, s, P.NUMBER, 'n');
        Matcher nm = P.NAME.matcher(s);
        while (nm.find()) {
            if (taken[nm.start()]) continue;
            String name = nm.group().trim().replaceAll("['’]s$", ""); // Milgram's -> Milgram (the 's stays outside the gap)
            boolean multi = name.contains(" ");
            String before = s.substring(0, nm.start()).trim();
            boolean sentenceStart = before.isEmpty() || before.matches(".*[.!?:;\"(]$");
            if (!multi && (sentenceStart || COMMON.contains(name) || name.length() < 4)) continue;
            if (multi && COMMON.contains(name.split("\\s+")[0])) continue;
            Term t = new Term(name, name, 'p', nm.start());
            for (int i = nm.start(); i < nm.end(); i++) taken[i] = true;
            if (good(t)) out.add(t);
        }
        return out;
    }

    private static void add(List<Term> out, boolean[] taken, String s, Pattern p, char kind) {
        Matcher m = p.matcher(s);
        while (m.find()) {
            if (taken[m.start()]) continue;
            for (int i = m.start(); i < m.end(); i++) taken[i] = true;
            out.add(new Term(m.group(), m.group(), kind, m.start()));
        }
    }

    /** Short enough to be a term (not a phrase), and not a bold lead-in like "**Shrink rule.**". */
    private static boolean good(Term t) {
        String p = t.plain().trim();
        int min = t.kind() == 'c' || t.kind() == 'y' || t.kind() == 'n' ? 2 : 4;
        return p.length() >= min && p.length() <= 40 && p.split("\\s+").length <= 5 && !p.matches(".*[.:!?]$");
    }

    /** Not the answer, and not a shorter or longer form of it (Milgram vs Stanley Milgram would both be right). */
    private static boolean distinct(Term t, Term answer) {
        String x = t.plain().toLowerCase(), y = answer.plain().toLowerCase();
        return !x.contains(y) && !y.contains(x);
    }

    private static char family(char kind) {
        return kind == 'y' || kind == 'n' ? 'n' : kind == 'c' ? 'c' : 'w';
    }

    /** Enough material to ask about? */
    boolean usable() {
        return !units.isEmpty() && pool.size() >= 4;
    }

    /** A random gap question, or null if this note can't make one. */
    Cards.Card next() {
        if (!usable()) return null;
        for (int attempt = 0; attempt < 30; attempt++) {
            Unit u = units.get(rng.nextInt(units.size()));
            List<Term> here = terms(u.text());
            if (here.isEmpty()) continue;
            // prefer what the writer marked as important
            List<Term> marked = new ArrayList<>();
            for (Term t : here) if (t.kind() == 'b' || t.kind() == 'c') marked.add(t);
            List<Term> from = marked.isEmpty() ? here : marked;
            Term answer = from.get(rng.nextInt(from.size()));

            // distractors: other terms from the note, same kind first
            List<Term> others = new ArrayList<>();
            for (Term t : pool) if (distinct(t, answer) && t.kind() == answer.kind()) others.add(t);
            Collections.shuffle(others, rng);
            if (others.size() < 3) {
                // then the same family (years with numbers, names with bold terms), then anything
                List<Term> rest = new ArrayList<>(pool);
                Collections.shuffle(rest, rng);
                rest.sort((x, y) -> Boolean.compare(family(y.kind()) == family(answer.kind()), family(x.kind()) == family(answer.kind())));
                for (Term t : rest) if (distinct(t, answer) && !others.contains(t)) others.add(t);
            }
            if (others.size() < 3) continue;

            List<String> options = new ArrayList<>();
            options.add(answer.raw());
            for (int i = 0; i < 3; i++) options.add(others.get(i).raw());
            Collections.shuffle(options, rng);
            // blank every occurrence, or a repeat later in the sentence gives the answer away
            String q = u.text().replace(answer.raw(), "_____");
            String topic = u.heading().isEmpty() ? "this page" : u.heading();
            return new Cards.Card(topic, q, answer.raw(), options, "");
        }
        return null;
    }
}
