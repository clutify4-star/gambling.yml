package dev.royalcasino.core;

import java.util.Set;

/** European roulette (single zero, 37 pockets). */
public final class Roulette {
    private Roulette() {}

    private static final Set<Integer> RED = Set.of(1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36);

    public enum Kind {
        STRAIGHT("number", 35), RED("red", 1), BLACK("black", 1), ODD("odd", 1), EVEN("even", 1),
        LOW("low", 1), HIGH("high", 1),
        DOZEN1("dozen1", 2), DOZEN2("dozen2", 2), DOZEN3("dozen3", 2),
        COL1("col1", 2), COL2("col2", 2), COL3("col3", 2);

        public final String id;
        public final int multiplier;   // profit multiple; total returned = stake * (multiplier + 1)
        Kind(String id, int multiplier) { this.id = id; this.multiplier = multiplier; }
    }

    /** {@code number} is only meaningful for STRAIGHT bets. */
    public record Bet(Kind kind, int number, long amount) {
        public String describe() {
            return kind == Kind.STRAIGHT ? "number " + number : kind.id;
        }
    }

    public static boolean isRed(int n) { return RED.contains(n); }

    public static String colourName(int n) {
        return n == 0 ? "green" : (isRed(n) ? "red" : "black");
    }

    public static boolean wins(Bet b, int pocket) {
        if (b.kind == Kind.STRAIGHT) return pocket == b.number;
        if (pocket == 0) return false;                       // zero beats every outside bet
        return switch (b.kind) {
            case RED -> isRed(pocket);
            case BLACK -> !isRed(pocket);
            case ODD -> pocket % 2 == 1;
            case EVEN -> pocket % 2 == 0;
            case LOW -> pocket <= 18;
            case HIGH -> pocket >= 19;
            case DOZEN1 -> pocket <= 12;
            case DOZEN2 -> pocket >= 13 && pocket <= 24;
            case DOZEN3 -> pocket >= 25;
            case COL1 -> pocket % 3 == 1;
            case COL2 -> pocket % 3 == 2;
            case COL3 -> pocket % 3 == 0;
            case STRAIGHT -> false;
        };
    }

    /** Total coins returned to the player for this bet (stake included), or 0 if it lost. */
    public static long payout(Bet b, int pocket) {
        return wins(b, pocket) ? b.amount * (b.kind.multiplier + 1) : 0;
    }
}
