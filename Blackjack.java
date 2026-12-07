package dev.royalcasino.core;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Single-player blackjack vs. a dealer who stands on all 17s. Blackjack pays 3:2. Hit, stand, double. */
public final class Blackjack {
    public enum Outcome { BLACKJACK, WIN, PUSH, LOSE, BUST }

    private final RandomGenerator rng;
    private final List<Card> deck;
    private final List<Card> player = new ArrayList<>();
    private final List<Card> dealer = new ArrayList<>();
    private long bet;
    private boolean finished;
    private boolean doubled;
    private Outcome outcome;

    public Blackjack(RandomGenerator rng, long bet) {
        this.rng = rng;
        this.deck = Card.shuffledDeck(rng);
        this.bet = bet;
        player.add(draw());
        dealer.add(draw());
        player.add(draw());
        dealer.add(draw());
        boolean pBj = isBlackjack(player);
        boolean dBj = isBlackjack(dealer);
        if (pBj || dBj) finish(pBj && dBj ? Outcome.PUSH : (pBj ? Outcome.BLACKJACK : Outcome.LOSE));
    }

    private Card draw() { return deck.remove(deck.size() - 1); }

    public static int value(List<Card> hand) {
        int total = 0, aces = 0;
        for (Card c : hand) {
            if (c.rank() == 14) { aces++; total += 11; }
            else total += Math.min(c.rank(), 10);
        }
        while (total > 21 && aces-- > 0) total -= 10;
        return total;
    }

    public static boolean isBlackjack(List<Card> hand) { return hand.size() == 2 && value(hand) == 21; }

    public boolean isFinished() { return finished; }
    public Outcome outcome() { return outcome; }
    public long bet() { return bet; }
    public boolean isDoubled() { return doubled; }
    public List<Card> playerHand() { return List.copyOf(player); }
    public List<Card> dealerHand() { return List.copyOf(dealer); }
    public boolean canDouble() { return !finished && player.size() == 2; }

    /** Dealer's visible card while the hand is live. */
    public Card dealerUpCard() { return dealer.get(0); }

    public void hit() {
        requireLive();
        player.add(draw());
        int v = value(player);
        if (v > 21) finish(Outcome.BUST);
        else if (v == 21) stand();
    }

    public void stand() {
        requireLive();
        while (value(dealer) < 17) dealer.add(draw());
        int p = value(player), d = value(dealer);
        if (d > 21 || p > d) finish(Outcome.WIN);
        else if (p == d) finish(Outcome.PUSH);
        else finish(Outcome.LOSE);
    }

    /** Doubles the stake, takes exactly one card, then stands. The caller must debit the extra stake. */
    public void doubleDown() {
        requireLive();
        if (!canDouble()) throw new IllegalStateException("can only double on the first two cards");
        doubled = true;
        bet *= 2;
        player.add(draw());
        if (value(player) > 21) finish(Outcome.BUST);
        else stand();
    }

    /** Total coins returned for the final outcome (stake included). */
    public long payout() {
        if (!finished) throw new IllegalStateException("hand still live");
        return switch (outcome) {
            case BLACKJACK -> bet + (bet * 3) / 2;
            case WIN -> bet * 2;
            case PUSH -> bet;
            case LOSE, BUST -> 0;
        };
    }

    private void finish(Outcome o) { finished = true; outcome = o; }
    private void requireLive() { if (finished) throw new IllegalStateException("hand is over"); }

    public static String show(List<Card> hand) {
        StringBuilder sb = new StringBuilder();
        for (Card c : hand) sb.append(sb.length() == 0 ? "" : " ").append(c);
        return sb.toString();
    }
}
