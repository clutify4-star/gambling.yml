package dev.royalcasino.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Three daily challenges, chosen deterministically from a pool by the calendar day. */
public final class Challenges {
    private Challenges() {}

    public record Def(String id, String text, String stat, long target, long reward) {}

    public static final List<Def> POOL = List.of(
        new Def("spin20",   "Spin any slot machine 20 times",               "spins",      20,   500),
        new Def("spin50",   "Spin any slot machine 50 times",               "spins",      50,  1200),
        new Def("roul5",    "Place 5 roulette bets",                        "roulette",    5,   400),
        new Def("bj3",      "Win 3 hands of blackjack",                     "bj_wins",     3,   600),
        new Def("poker10",  "Play 10 video poker hands",                    "poker",      10,   600),
        new Def("poker3",   "Make Two Pair or better in poker 3 times",     "poker_good",  3,   700),
        new Def("wager5k",  "Wager 5,000 coins in total",                   "wagered",  5000,   800),
        new Def("bigslot",  "Win 10x or more on a single slot spin",        "big_slot",    1,  1000)
    );

    public static List<Def> forDay(long epochDay) {
        List<Def> pool = new ArrayList<>(POOL);
        Collections.shuffle(pool, new Random(epochDay * 7919L + 13));
        return List.copyOf(pool.subList(0, 3));
    }
}
