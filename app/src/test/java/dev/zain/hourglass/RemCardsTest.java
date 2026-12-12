package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class RemCardsTest {
    @Test
    public void listGradeFromLines() {
        assertEquals(2, RemCards.gradeForLines(5, 0)); // all ticked: good
        assertEquals(1, RemCards.gradeForLines(5, 1)); // one cross: hard
        assertEquals(0, RemCards.gradeForLines(5, 2)); // more: again
        assertEquals(0, RemCards.gradeForLines(1, 1)); // the only line missed: again
    }
}
