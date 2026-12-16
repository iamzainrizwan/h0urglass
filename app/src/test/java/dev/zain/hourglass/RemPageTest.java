package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.junit.Test;

public class RemPageTest {
    @Test public void aWeekIsAPage() {
        String id = RemCards.page("INS", "Week 9: Web Services");
        assertTrue(RemCards.isPage(id));
        assertFalse(RemCards.isPage("builtin:java.md"));
        assertFalse(RemCards.isPage(null));
        assertEquals("ins · week 9: web services", Notes.title(id));
        assertTrue(Picks.has(Set.of(RemCards.pageKey(id)), Picks.remKey("INS", "Week 9: Web Services / JSON Schema / Web services")));
        assertFalse(Picks.has(Set.of(RemCards.pageKey(id)), Picks.remKey("INS", "Week 10 - Semantic web / RDFa")));
    }

    @Test public void cardsOutsideAnyWeek() {
        assertTrue(Picks.has(Set.of(RemCards.pageKey(RemCards.page("FC2", ""))), Picks.remKey("FC2", "")));
    }
}
