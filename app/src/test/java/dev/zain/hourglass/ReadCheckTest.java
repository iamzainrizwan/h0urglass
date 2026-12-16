package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReadCheckTest {
    @Test public void twoPerThingFiveAtMost() {
        assertEquals(2, Config.steepReadQuestions(0)); // nothing long enough to count: the page in hand
        assertEquals(2, Config.steepReadQuestions(1));
        assertEquals(4, Config.steepReadQuestions(2));
        assertEquals(5, Config.steepReadQuestions(3));
        assertEquals(5, Config.steepReadQuestions(9));
    }
}
