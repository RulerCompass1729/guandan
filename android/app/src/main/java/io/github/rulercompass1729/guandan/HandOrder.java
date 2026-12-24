package io.github.rulercompass1729.guandan;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The player's own arrangement of the hand. Cards are known by id; nothing here changes the game. */
final class HandOrder {
    private HandOrder() {}

    /** The arranged cards still in hand keep their order; cards not arranged yet follow in dealt order. */
    static List<Integer> apply(List<Integer> arranged, List<Integer> hand) {
        List<Integer> shown = new ArrayList<>();
        for (Integer id : arranged) {
            if (hand.contains(id) && !shown.contains(id)) shown.add(id);
        }
        for (Integer id : hand) {
            if (!shown.contains(id)) shown.add(id);
        }
        return shown;
    }

    /** Puts the moving cards, in their current order, just before the target card; no target means the end. */
    static List<Integer> move(List<Integer> order, Set<Integer> moving, Integer target) {
        if (target != null && moving.contains(target)) return new ArrayList<>(order);
        List<Integer> block = new ArrayList<>();
        List<Integer> rest = new ArrayList<>();
        for (Integer id : order) {
            if (moving.contains(id)) block.add(id);
            else rest.add(id);
        }
        int at = rest.size();
        if (target != null && rest.contains(target)) at = rest.indexOf(target);
        rest.addAll(at, block);
        return rest;
    }

    static String encode(String roundId, List<Integer> order) {
        StringBuilder text = new StringBuilder(roundId).append('|');
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) text.append(',');
            text.append(order.get(i));
        }
        return text.toString();
    }

    /** Empty when the saved arrangement belongs to another round or cannot be read. */
    static List<Integer> decode(String saved, String roundId) {
        List<Integer> order = new ArrayList<>();
        int split = saved.lastIndexOf('|');
        if (split < 0 || !saved.substring(0, split).equals(roundId)) return order;
        for (String part : saved.substring(split + 1).split(",")) {
            if (part.isEmpty()) continue;
            try {
                order.add(Integer.parseInt(part));
            } catch (NumberFormatException error) {
                return new ArrayList<>();
            }
        }
        return order;
    }
}
