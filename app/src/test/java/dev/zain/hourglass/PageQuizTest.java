package dev.zain.hourglass;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashSet;

/** The reading check's question maker, on notes with and without markup. */
public class PageQuizTest {
    static final String HISTORY = "# The First World War\n\n"
            + "The war began after the assassination of Archduke Franz Ferdinand in Sarajevo in June 1914, which led Austria-Hungary to declare war on Serbia.\n\n"
            + "The Treaty of Versailles was signed in 1919 and forced Germany to accept blame and pay reparations of 132 billion marks.\n\n"
            + "In 1963 Stanley Milgram found that 65% of participants delivered the maximum shock when instructed by an experimenter.\n\n"
            + "Zimbardo ran the Stanford Prison Experiment in 1971, ending it after just 6 days because guards became abusive.\n";

    static final String MARKED = "# Heaps\n\n"
            + "Top-k: keep a **min-heap of size k** and pop when it grows past k, which costs **O(n log k)** overall.\n\n"
            + "`heapq` is functions on a plain list: `heappush`, `heappop`, and `heapify` which runs in linear time.\n";

    @Test public void plainNotesMakeQuestions() {
        PageQuiz q = new PageQuiz(HISTORY);
        assertTrue(q.usable());
        for (int i = 0; i < 200; i++) check(q.next());
    }

    @Test public void markedTermsArePreferred() {
        PageQuiz q = new PageQuiz(MARKED);
        assertTrue(q.usable());
        for (int i = 0; i < 100; i++) {
            Cards.Card c = q.next();
            check(c);
            assertTrue("answer should be a marked term: " + c.answer(), c.answer().startsWith("**") || c.answer().startsWith("`"));
        }
    }

    @Test public void tooLittleIsNotUsable() {
        assertFalse(new PageQuiz("just a short line").usable());
        assertFalse(new PageQuiz("").usable());
    }

    /** Four distinct options, the answer among them, blanked out of the question, no option a form of another. */
    static void check(Cards.Card c) {
        assertNotNull(c);
        assertEquals(4, c.options().size());
        assertEquals(4, new HashSet<>(c.options()).size());
        assertTrue(c.options().contains(c.answer()));
        assertTrue(c.question().contains("_____"));
        assertFalse("answer still visible in: " + c.question(), c.question().contains(c.answer()));
        for (String o : c.options()) {
            if (o.equals(c.answer())) continue;
            String a = c.answer().toLowerCase(), b = o.toLowerCase();
            assertFalse(o + " overlaps " + c.answer(), a.contains(b) || b.contains(a));
        }
    }
}
