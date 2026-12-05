package dev.zain.hourglass;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BudgetTest {
    private static final long M = 60_000L;

    @Test public void normalBankCarriesThroughTheDay() {
        long[] dep = {20 * M, 0, 50 * M, 0}; // midnight's free 20, nothing at 06, refresh + boost at 12
        assertEquals(70 * M - 45 * M, Budget.balance(false, 2, dep, 45 * M));
    }

    @Test public void unearnedWindowSpendsTheBank() {
        long[] dep = {20 * M, 0, 0, 0};
        assertEquals(5 * M, Budget.balance(false, 1, dep, 15 * M));
    }

    @Test public void steepBankOnlyHasThisWindow() {
        long[] dep = {20 * M, 20 * M, 0, 0};
        assertEquals(0, Budget.balance(true, 2, dep, 0));
        assertEquals(12 * M, Budget.balance(true, 1, dep, 8 * M));
    }
}
