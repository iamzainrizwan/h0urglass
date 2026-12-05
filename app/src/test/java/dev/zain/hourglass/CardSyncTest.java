package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The per-card merge with Claude Code's copy: the later answer wins. */
public class CardSyncTest {
    @Test
    public void unseenCardIsTaken() {
        assertEquals("2,500,100", Cards.newer(null, 2, 500, 100));
    }

    @Test
    public void laterAnswerWins() {
        assertEquals("0,90,200", Cards.newer("3,900,100", 0, 90, 200));
        assertNull(Cards.newer("3,900,300", 0, 90, 200));
        assertNull(Cards.newer("3,900,200", 0, 90, 200)); // a tie keeps what's here
    }

    @Test
    public void entriesWithoutATimeLoseToAnyAnswer() {
        assertEquals("1,50,1", Cards.newer("4,999", 1, 50, 1));
        assertNull(Cards.newer("4,999", 1, 50, 0));
    }

    @Test
    public void boxIsClamped() {
        assertEquals("5,1,2", Cards.newer(null, 99, 1, 2));
    }
}
