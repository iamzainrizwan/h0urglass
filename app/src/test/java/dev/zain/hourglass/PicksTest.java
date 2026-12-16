package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.Test;

public class PicksTest {
    private static final String W1 = Picks.key("rem", "FC2", "Week 1"), W10 = Picks.key("rem", "FC2", "Week 10"), FC2 = Picks.key("rem", "FC2");
    private static final String DFA = Picks.remKey("FC2", "Week 1 / Automata / DFA"), TM = Picks.remKey("FC2", "Week 1 / Turing"),
            BARE = Picks.remKey("FC2", "Week 1"), LIMITS = Picks.remKey("FC2", "Week 10 / Limits"), JAVA = Picks.deckKey("java");
    private static final List<String> ALL = List.of(DFA, TM, BARE, LIMITS, JAVA);

    @Test public void aWeekCoversItsTopicsOnly() {
        assertTrue(Picks.has(Set.of(W1), DFA));
        assertTrue(Picks.has(Set.of(W1), BARE));
        assertFalse(Picks.has(Set.of(W1), LIMITS)); // week 10 isn't week 1
        assertEquals("Automata", Picks.name(DFA)); // deeper headings fold into the topic
        assertEquals(Set.of(W1, W10), Picks.children(FC2, ALL));
    }

    @Test public void pickingAParentReplacesItsChildren() {
        assertEquals(Set.of(W1, JAVA), Picks.toggle(Set.of(DFA, JAVA), W1, ALL));
        assertEquals('-', Picks.state(Set.of(DFA), W1, ALL));
        assertEquals('x', Picks.state(Set.of(DFA, TM, BARE), W1, ALL));
    }

    @Test public void droppingAChildKeepsTheRest() {
        assertEquals(Set.of(W10, TM, BARE), Picks.toggle(Set.of(FC2), DFA, ALL));
        assertEquals(Set.of(W10), Picks.toggle(Set.of(FC2), W1, ALL));
        assertEquals(Set.of(), Picks.toggle(Set.of(DFA, TM, BARE), W1, ALL)); // ticked one by one
    }
}
