package dev.royalcasino.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;

/** Jacks-or-Better video poker with an 8/5 paytable: deal five, hold any, draw once. */
public final class VideoPoker {
    public enum Rank {
        NOTHING("Nothing", 0), JACKS_OR_BETTER("Jacks or Better", 1), TWO_PAIR("Two Pair", 2),
        THREE_KIND("Three of a Kind", 3), STRAIGHT("Straight", 4), FLUSH("Flush", 5),
        FULL_HOUSE("Full House", 8), FOUR_KIND("Four of a Kind", 25),
        STRAIGHT_FLUSH("Straight Flush", 50), ROYAL_FLUSH("Royal Flush", 250);

        public final String label;
        public final int multiplier;
        Rank(String label, int multiplier) { this.label = label; this.multiplier = multiplier; }
    }

    private final List<Card> deck;
    private final Card[] hand = new Card[5];
    private final long bet;
    private boolean drawn;

    public VideoPoker(RandomGenerator rng, long bet) {
        this.deck = Card.shuffledDeck(rng);
        this.bet = bet;
        for (int i = 0; i < 5; i++) hand[i] = deck.remove(deck.size() - 1);
    }

    public long bet() { return bet; }
    public boolean isDrawn() { return drawn; }
    public List<Card> hand() { return List.of(hand); }

    /** @param held positions 0..4 to keep; everything else is replaced. */
    public Rank draw(boolean[] held) {
        if (drawn) throw new IllegalStateException("already drawn");
        for (int i = 0; i < 5; i++) if (!held[i]) hand[i] = deck.remove(deck.size() - 1);
        drawn = true;
        return evaluate(List.of(hand));
    }

    public long payout() {
        if (!drawn) throw new IllegalStateException("not drawn yet");
        return bet * evaluate(List.of(hand)).multiplier;
    }

    public static Rank evaluate(List<Card> cards) {
        int[] ranks = cards.stream().mapToInt(Card::rank).sorted().toArray();
        boolean flush = cards.stream().map(Card::suit).distinct().count() == 1;
        boolean straight = isStraight(ranks);
        int[] counts = new int[15];
        for (int r : ranks) counts[r]++;
        int pairs = 0, trips = 0, quads = 0, highPair = 0;
        for (int r = 2; r <= 14; r++) {
            if (counts[r] == 2) { pairs++; if (r >= 11) highPair++; }
            else if (counts[r] == 3) trips++;
            else if (counts[r] == 4) quads++;
        }
        boolean royal = Arrays.equals(ranks, new int[]{10, 11, 12, 13, 14});
        if (straight && flush) return royal ? Rank.ROYAL_FLUSH : Rank.STRAIGHT_FLUSH;
        if (quads == 1) return Rank.FOUR_KIND;
        if (trips == 1 && pairs == 1) return Rank.FULL_HOUSE;
        if (flush) return Rank.FLUSH;
        if (straight) return Rank.STRAIGHT;
        if (trips == 1) return Rank.THREE_KIND;
        if (pairs == 2) return Rank.TWO_PAIR;
        if (pairs == 1 && highPair == 1) return Rank.JACKS_OR_BETTER;
        return Rank.NOTHING;
    }

    private static boolean isStraight(int[] sorted) {
        boolean seq = true;
        for (int i = 1; i < 5; i++) if (sorted[i] != sorted[i - 1] + 1) { seq = false; break; }
        // wheel: A-2-3-4-5
        return seq || Arrays.equals(sorted, new int[]{2, 3, 4, 5, 14});
    }

    /** Parses "135" into held positions (1-based). "0" or "none" holds nothing; "all" holds everything. */
    public static boolean[] parseHolds(String s) {
        boolean[] held = new boolean[5];
        String t = s.trim().toLowerCase();
        if (t.equals("all")) { Arrays.fill(held, true); return held; }
        if (t.equals("0") || t.equals("none")) return held;
        for (char ch : t.toCharArray()) {
            if (ch < '1' || ch > '5') throw new IllegalArgumentException("use digits 1-5, e.g. 135");
            held[ch - '1'] = true;
        }
        return held;
    }

    public static String show(List<Card> cards) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) parts.add((i + 1) + ":" + cards.get(i));
        return String.join("  ", parts);
    }
}
