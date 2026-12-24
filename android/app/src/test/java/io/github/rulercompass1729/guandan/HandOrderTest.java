package io.github.rulercompass1729.guandan;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class HandOrderTest {
    private static List<Integer> list(Integer... ids) { return Arrays.asList(ids); }
    private static Set<Integer> set(Integer... ids) { return new HashSet<>(Arrays.asList(ids)); }

    @Test public void untouchedHandKeepsDealtOrder() {
        assertEquals(list(5, 6, 7), HandOrder.apply(Collections.<Integer>emptyList(), list(5, 6, 7)));
    }
    @Test public void playedCardsDropOutAndNewCardsGoLast() {
        assertEquals(list(9, 5, 7, 8), HandOrder.apply(list(9, 6, 5), list(5, 7, 8, 9)));
    }
    @Test public void oneCardMovesBeforeItsTargetInEitherDirection() {
        assertEquals(list(1, 4, 2, 3, 5), HandOrder.move(list(1, 2, 3, 4, 5), set(4), 2));
        assertEquals(list(1, 3, 2, 4, 5), HandOrder.move(list(1, 2, 3, 4, 5), set(2), 4));
    }
    @Test public void selectedCardsMoveTogetherKeepingTheirOrder() {
        assertEquals(list(2, 5, 1, 3, 4), HandOrder.move(list(1, 2, 3, 4, 5), set(5, 2), 1));
    }
    @Test public void noTargetMeansTheEnd() {
        assertEquals(list(2, 4, 5, 1, 3), HandOrder.move(list(1, 2, 3, 4, 5), set(1, 3), null));
    }
    @Test public void droppingOnAMovingCardChangesNothing() {
        assertEquals(list(1, 2, 3), HandOrder.move(list(1, 2, 3), set(2, 3), 3));
    }
    @Test public void everyMoveKeepsExactlyTheSameCards() {
        List<Integer> order = list(1, 2, 3, 4, 5, 6);
        List<Integer> moved = HandOrder.move(order, set(6, 1, 99), 4);
        assertEquals(order.size(), moved.size());
        assertEquals(new HashSet<>(order), new HashSet<>(moved));
    }
    @Test public void arrangementIsSavedPerRound() {
        String saved = HandOrder.encode("practice-2-ab|cd", list(7, 3, 12));
        assertEquals(list(7, 3, 12), HandOrder.decode(saved, "practice-2-ab|cd"));
        assertTrue(HandOrder.decode(saved, "practice-3-ef").isEmpty());
        assertTrue(HandOrder.decode("", "practice-2-ab|cd").isEmpty());
        assertTrue(HandOrder.decode("practice-2-ab|cd|7,x", "practice-2-ab|cd").isEmpty());
    }
}
