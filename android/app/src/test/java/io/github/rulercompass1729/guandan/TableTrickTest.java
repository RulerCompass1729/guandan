package io.github.rulercompass1729.guandan;

import static org.junit.Assert.*;
import org.junit.Test;

public class TableTrickTest {
    @Test public void emptyHistoryShowsNothing() {
        assertArrayEquals(new int[] { -1, -1, -1, -1 }, TableTrick.latest(new int[0], new int[0]));
    }
    @Test public void onlyTheNewestTrickIsShown() {
        int[] seats = { 0, 1, 2, 3, 1, 2 };
        int[] tricks = { 1, 1, 1, 1, 2, 2 };
        assertArrayEquals(new int[] { -1, 4, 5, -1 }, TableTrick.latest(seats, tricks));
    }
    @Test public void aSeatThatActedTwiceShowsItsLatestAction() {
        int[] seats = { 0, 1, 2, 3, 0, 1 };
        int[] tricks = { 3, 3, 3, 3, 3, 3 };
        assertArrayEquals(new int[] { 4, 5, 2, 3 }, TableTrick.latest(seats, tricks));
    }
    @Test public void cardsOverlapOnlyWhenTheyDoNotFit() {
        assertEquals(31, TableTrick.step(1, 28, 3, 10));
        assertEquals(31, TableTrick.step(5, 28, 3, 200));
        assertEquals(18, TableTrick.step(10, 28, 3, 190));
        assertEquals(1, TableTrick.step(10, 28, 3, 20));
    }
}
