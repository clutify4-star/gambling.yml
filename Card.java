package dev.royalcasino.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/** rank 2..14 (11=J, 12=Q, 13=K, 14=A), suit 0..3. */
public record Card(int rank, int suit) {
    private static final String[] SUITS = {"Spades", "Hearts", "Diamonds", "Clubs"};
    private static final String SUIT_CHARS = "SHDC";

    public String rankLabel() {
        return switch (rank) {
            case 11 -> "J";
            case 12 -> "Q";
            case 13 -> "K";
            case 14 -> "A";
            default -> Integer.toString(rank);
        };
    }

    public String suitName() { return SUITS[suit]; }
    public boolean isRedSuit() { return suit == 1 || suit == 2; }

    @Override public String toString() { return rankLabel() + SUIT_CHARS.charAt(suit); }

    public static List<Card> shuffledDeck(RandomGenerator rng) {
        List<Card> d = new ArrayList<>(52);
        for (int s = 0; s < 4; s++) for (int r = 2; r <= 14; r++) d.add(new Card(r, s));
        Collections.shuffle(d, rng);
        return d;
    }
}
