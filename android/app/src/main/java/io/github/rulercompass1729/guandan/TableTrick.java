package io.github.rulercompass1729.guandan;

/** Picks what the table shows from the round history. */
final class TableTrick {
    private TableTrick() {}

    /** For seats 0..3: the history index of that seat's latest action in the newest trick, or -1. */
    static int[] latest(int[] seats, int[] tricks) {
        int[] shown = { -1, -1, -1, -1 };
        if (seats.length == 0) return shown;
        int newest = tricks[tricks.length - 1];
        for (int i = seats.length - 1; i >= 0 && tricks[i] == newest; i--) {
            int seat = seats[i];
            if (seat >= 0 && seat < 4 && shown[seat] < 0) shown[seat] = i;
        }
        return shown;
    }

    /** Space between the left edges of overlapped cards so that count cards fit; never wider than side by side. */
    static int step(int count, int cardWidth, int gap, int available) {
        int sideBySide = cardWidth + gap;
        if (count <= 1) return sideBySide;
        int fitted = (available - cardWidth) / (count - 1);
        return Math.max(1, Math.min(sideBySide, fitted));
    }
}
