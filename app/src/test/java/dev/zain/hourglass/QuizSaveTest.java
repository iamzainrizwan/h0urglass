package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;

import java.util.Calendar;
import org.junit.Test;

public class QuizSaveTest {
    private static long at(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 5, h, m, 30);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @Test public void lastsUntilTheHourEnds() {
        assertEquals(at(15, 0) - 30_000, QuizActivity.saveExpiry(at(14, 10)));
        assertEquals(at(15, 0) - 30_000, QuizActivity.saveExpiry(at(14, 54)));
    }

    @Test public void lateStartGetsTenMoreMinutes() {
        assertEquals(at(15, 10) - 30_000, QuizActivity.saveExpiry(at(14, 55)));
        assertEquals(at(0, 10) - 30_000 + 24 * 3600_000L, QuizActivity.saveExpiry(at(23, 59)));
    }
}
