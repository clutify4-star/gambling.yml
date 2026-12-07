package dev.royalcasino.core;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Three-reel slot machines. Each reel is a weighted strip; a spin picks one symbol per reel
 * uniformly from the strip. Payout: three of a kind pays the symbol multiplier, exactly two
 * cherries pays {@code pairCherry}. {@link Machine#exactRtp()} enumerates every outcome, so the
 * advertised return-to-player is exact rather than estimated.
 */
public final class Slots {
    private Slots() {}

    public enum Symbol {
        CHERRY("Cherry"), LEMON("Lemon"), BELL("Bell"), BAR("BAR"), SEVEN("Seven"), DIAMOND("Diamond");
        public final String label;
        Symbol(String label) { this.label = label; }
    }

    public enum Machine {
        //            id          name              weights (per symbol)       3-of-a-kind multipliers      2 cherries
        CLASSIC("classic",   "Classic Fruits", new int[]{9, 7, 5, 3, 2, 1},  new int[]{5, 9, 14, 29, 72, 180},   2),
        GOLD_RUSH("goldrush", "Gold Rush",     new int[]{10, 8, 5, 3, 2, 1}, new int[]{7, 11, 20, 40, 99, 275},  1),
        DIAMOND("diamond",   "Diamond Royale", new int[]{11, 8, 5, 3, 2, 1}, new int[]{6, 10, 20, 41, 102, 425}, 1);

        public final String id;
        public final String displayName;
        private final int[] weights;
        private final int[] triple;
        private final int pairCherry;
        private final Symbol[] strip;

        Machine(String id, String displayName, int[] weights, int[] triple, int pairCherry) {
            this.id = id;
            this.displayName = displayName;
            this.weights = weights;
            this.triple = triple;
            this.pairCherry = pairCherry;
            List<Symbol> s = new ArrayList<>();
            for (int i = 0; i < weights.length; i++)
                for (int k = 0; k < weights[i]; k++) s.add(Symbol.values()[i]);
            this.strip = s.toArray(new Symbol[0]);
        }

        public static Machine byId(String id) {
            for (Machine m : values()) if (m.id.equalsIgnoreCase(id)) return m;
            return null;
        }

        public int tripleMultiplier(Symbol s) { return triple[s.ordinal()]; }
        public int pairCherryMultiplier() { return pairCherry; }
        public int stripLength() { return strip.length; }

        public Spin spin(RandomGenerator rng) {
            Symbol[] reels = new Symbol[3];
            for (int i = 0; i < 3; i++) reels[i] = strip[rng.nextInt(strip.length)];
            return new Spin(this, reels, multiplierFor(reels));
        }

        int multiplierFor(Symbol[] r) {
            if (r[0] == r[1] && r[1] == r[2]) return triple[r[0].ordinal()];
            int cherries = 0;
            for (Symbol s : r) if (s == Symbol.CHERRY) cherries++;
            return cherries == 2 ? pairCherry : 0;
        }

        /** Exact return-to-player as a fraction (0.95 = 95%), by enumerating all outcomes. */
        public double exactRtp() {
            long total = 0;
            long n = strip.length;
            for (Symbol a : strip) for (Symbol b : strip) for (Symbol c : strip)
                total += multiplierFor(new Symbol[]{a, b, c});
            return (double) total / (n * n * n);
        }

        /** Chance that a spin pays anything. */
        public double hitFrequency() {
            long hits = 0;
            long n = strip.length;
            for (Symbol a : strip) for (Symbol b : strip) for (Symbol c : strip)
                if (multiplierFor(new Symbol[]{a, b, c}) > 0) hits++;
            return (double) hits / (n * n * n);
        }
    }

    public record Spin(Machine machine, Symbol[] reels, int multiplier) {
        public boolean isJackpot() {
            return reels[0] == Symbol.DIAMOND && reels[1] == Symbol.DIAMOND && reels[2] == Symbol.DIAMOND;
        }
        public String reelText() {
            return "[ " + reels[0].label + " | " + reels[1].label + " | " + reels[2].label + " ]";
        }
    }
}
