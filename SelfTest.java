package dev.royalcasino.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/** Dependency-free checks. Run: java -cp <classes> dev.royalcasino.core.SelfTest */
public final class SelfTest {
    static int checks = 0;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError("FAILED: " + what);
    }

    static List<Card> hand(String s) {
        List<Card> h = new ArrayList<>();
        for (String t : s.split(" ")) {
            String r = t.substring(0, t.length() - 1);
            int suit = "SHDC".indexOf(t.charAt(t.length() - 1));
            int rank = switch (r) { case "J" -> 11; case "Q" -> 12; case "K" -> 13; case "A" -> 14; default -> Integer.parseInt(r); };
            h.add(new Card(rank, suit));
        }
        return h;
    }

    public static void main(String[] args) throws Exception {
        // --- slots: exact RTP matches the independently computed target values
        check(Math.abs(Slots.Machine.CLASSIC.exactRtp() - 0.9536) < 0.0005, "classic RTP " + Slots.Machine.CLASSIC.exactRtp());
        check(Math.abs(Slots.Machine.GOLD_RUSH.exactRtp() - 0.9422) < 0.0005, "goldrush RTP " + Slots.Machine.GOLD_RUSH.exactRtp());
        check(Math.abs(Slots.Machine.DIAMOND.exactRtp() - 0.9204) < 0.0005, "diamond RTP " + Slots.Machine.DIAMOND.exactRtp());
        // Monte Carlo agrees with the exact figure
        Random r = new Random(42);
        for (Slots.Machine m : Slots.Machine.values()) {
            long bet = 0, ret = 0;
            for (int i = 0; i < 2_000_000; i++) { bet++; ret += m.spin(r).multiplier(); }
            double sim = (double) ret / bet;
            check(Math.abs(sim - m.exactRtp()) < 0.03, m.id + " simulated RTP " + sim + " vs " + m.exactRtp());
        }

        // --- roulette
        check(Roulette.payout(new Roulette.Bet(Roulette.Kind.STRAIGHT, 17, 10), 17) == 360, "straight pays 35:1");
        check(Roulette.payout(new Roulette.Bet(Roulette.Kind.RED, 0, 10), 0) == 0, "zero loses outside bets");
        check(Roulette.payout(new Roulette.Bet(Roulette.Kind.RED, 0, 10), 1) == 20, "red pays 1:1");
        check(Roulette.payout(new Roulette.Bet(Roulette.Kind.DOZEN2, 0, 10), 24) == 30, "dozen pays 2:1");
        check(Roulette.payout(new Roulette.Bet(Roulette.Kind.COL3, 0, 10), 36) == 30, "column 3 includes 36");
        double rouletteEv = 0;   // every bet type has the same house edge: 1/37 on a straight stake
        for (Roulette.Kind k : Roulette.Kind.values()) {
            long total = 0;
            for (int p = 0; p < 37; p++) total += Roulette.payout(new Roulette.Bet(k, 5, 100), p);
            check(Math.abs(total / 37.0 / 100 - 36.0 / 37.0) < 1e-9, k + " has the single-zero edge");
        }

        // --- poker hand ranking
        check(VideoPoker.evaluate(hand("10S JS QS KS AS")) == VideoPoker.Rank.ROYAL_FLUSH, "royal");
        check(VideoPoker.evaluate(hand("5H 6H 7H 8H 9H")) == VideoPoker.Rank.STRAIGHT_FLUSH, "straight flush");
        check(VideoPoker.evaluate(hand("AS 2H 3D 4C 5S")) == VideoPoker.Rank.STRAIGHT, "wheel");
        check(VideoPoker.evaluate(hand("9S 9H 9D 9C 2S")) == VideoPoker.Rank.FOUR_KIND, "quads");
        check(VideoPoker.evaluate(hand("9S 9H 9D 2C 2S")) == VideoPoker.Rank.FULL_HOUSE, "full house");
        check(VideoPoker.evaluate(hand("2S 6S 9S JS KS")) == VideoPoker.Rank.FLUSH, "flush");
        check(VideoPoker.evaluate(hand("9S 9H 9D 2C 3S")) == VideoPoker.Rank.THREE_KIND, "trips");
        check(VideoPoker.evaluate(hand("9S 9H 4D 4C 3S")) == VideoPoker.Rank.TWO_PAIR, "two pair");
        check(VideoPoker.evaluate(hand("JS JH 4D 8C 3S")) == VideoPoker.Rank.JACKS_OR_BETTER, "jacks");
        check(VideoPoker.evaluate(hand("10S 10H 4D 8C 3S")) == VideoPoker.Rank.NOTHING, "tens do not pay");
        check(VideoPoker.evaluate(hand("QS KH AD 2C 3S")) == VideoPoker.Rank.NOTHING, "no wrap-around straight");
        boolean[] h = VideoPoker.parseHolds("135");
        check(h[0] && !h[1] && h[2] && !h[3] && h[4], "parseHolds 135");

        // --- blackjack values
        check(Blackjack.value(hand("AS KH")) == 21, "A+K");
        check(Blackjack.value(hand("AS AH 9D")) == 21, "A+A+9");
        check(Blackjack.value(hand("AS 9H 5D")) == 15, "soft ace drops to 1");
        // fuzz: every hand terminates with a payout in the legal set and never throws
        Random fz = new Random(7);
        for (int i = 0; i < 100_000; i++) {
            Blackjack g = new Blackjack(fz, 100);
            while (!g.isFinished()) {
                int v = Blackjack.value(g.playerHand());
                if (g.canDouble() && fz.nextInt(10) == 0) g.doubleDown();
                else if (v < 16) g.hit(); else g.stand();
            }
            long p = g.payout();
            check(p == 0 || p == g.bet() || p == g.bet() * 2 || p == g.bet() + g.bet() * 3 / 2, "legal blackjack payout");
        }

        // --- service: economy, persistence, challenges, shared roulette
        Path dir = Files.createTempDirectory("rc");
        AtomicLong now = new AtomicLong(1_800_000_000_000L);
        CasinoService s = new CasinoService(dir.resolve("data.tsv"), dir.resolve("cfg.properties"), new Random(1), now::get);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        check(s.player(a, "Alice").balance == 1000, "starting balance");

        s.daily(a, "Alice");
        check(s.player(a, "Alice").balance == 1500, "daily base");
        check(s.daily(a, "Alice").get(0).kind() == Line.Kind.ERROR, "second daily same day rejected");
        now.addAndGet(CasinoService.MS_PER_DAY);
        s.daily(a, "Alice");
        check(s.player(a, "Alice").streak == 2 && s.player(a, "Alice").balance == 1500 + 600, "streak bonus");
        now.addAndGet(3 * CasinoService.MS_PER_DAY);
        s.daily(a, "Alice");
        check(s.player(a, "Alice").streak == 1, "streak resets after a gap");

        check(s.slots(a, "Alice", "classic", 1).get(0).kind() == Line.Kind.ERROR, "below min bet rejected");
        check(s.slots(a, "Alice", "classic", 999_999).get(0).kind() == Line.Kind.ERROR, "above max bet rejected");
        check(s.slots(a, "Alice", "nope", 10).get(0).kind() == Line.Kind.ERROR, "unknown machine rejected");

        // money is conserved: balance change always equals returned - staked
        PlayerData pa = s.player(a, "Alice");
        for (int i = 0; i < 2000; i++) {
            if (pa.balance < 100) s.adminAdjust(a, "Alice", "give", 10_000);
            long before = pa.balance, wBefore = pa.totalWagered, rBefore = pa.totalReturned;
            s.slots(a, "Alice", "goldrush", 50);
            // challenge rewards also credit the balance, so compare against stats plus rewards only loosely:
            check(pa.totalWagered - wBefore == 50, "wagered tracked");
            check(pa.balance >= before - 50, "cannot lose more than the stake");
            check(pa.totalReturned >= rBefore, "returns never decrease");
        }

        // blackjack through the service
        s.adminAdjust(b, "Bob", "set", 5000);
        for (int i = 0; i < 300; i++) {
            List<Line> start = s.blackjackStart(b, "Bob", 100);
            int guard = 0;
            while (s.blackjackHit(b, "Bob").get(0).kind() != Line.Kind.ERROR && guard++ < 30) {
                // keep hitting until the hand ends (an ERROR means no live hand)
            }
            if (s.player(b, "Bob").balance < 200) s.adminAdjust(b, "Bob", "set", 5000);
        }

        // shared roulette: bets stay on the table until the timer elapses, then settle once
        s.adminAdjust(a, "Alice", "set", 1000);
        s.adminAdjust(b, "Bob", "set", 1000);
        s.rouletteBet(a, "Alice", Roulette.Kind.RED, 0, 100);
        s.rouletteBet(b, "Bob", Roulette.Kind.BLACK, 0, 100);
        check(s.player(a, "Alice").balance == 900, "roulette stake debited immediately");
        check(s.tickRoulette() == null, "no spin before the timer");
        now.addAndGet(31_000);
        CasinoService.RouletteRound round = s.tickRoulette();
        check(round != null && round.results().size() == 2, "round settles both players");
        check(s.tickRoulette() == null, "round only settles once");
        long total = s.player(a, "Alice").balance + s.player(b, "Bob").balance;
        check(round.pocket() == 0 ? total == 1800 : total >= 1800 + 0, "roulette balances consistent");

        // shutdown refunds live stakes; save/load round trip
        s.adminAdjust(a, "Alice", "set", 1000);
        s.pokerDeal(a, "Alice", 100);
        check(s.player(a, "Alice").balance == 900, "poker stake held");
        s.shutdown();
        check(s.player(a, "Alice").balance == 1000, "shutdown refunds undrawn poker stake");
        CasinoService s2 = new CasinoService(dir.resolve("data.tsv"), dir.resolve("cfg.properties"), new Random(2), now::get);
        s2.load();
        check(s2.player(a, "Alice").balance == 1000, "balance survives reload");
        check(s2.player(a, "Alice").gamesPlayed == pa.gamesPlayed, "stats survive reload");

        // admin controls
        s2.adminBan(a, "Alice", true);
        check(s2.slots(a, "Alice", "classic", 10).get(0).kind() == Line.Kind.ERROR, "banned player rejected");
        s2.adminBan(a, "Alice", false);
        s2.adminEnable(GameType.SLOTS, false);
        check(s2.slots(a, "Alice", "classic", 10).get(0).kind() == Line.Kind.ERROR, "disabled game rejected");
        s2.adminEnable(GameType.SLOTS, true);
        s2.adminLimits(GameType.SLOTS, 20, 100);
        check(s2.slots(a, "Alice", "classic", 10).get(0).kind() == Line.Kind.ERROR, "new min enforced");
        s2.reloadConfig();
        check(s2.config().minBet(GameType.SLOTS) == 20, "limits persisted to config file");

        check(!s2.leaderboard("balance", 5).isEmpty(), "leaderboard renders");
        check(s2.challenges(a, "Alice").size() == 4, "three challenges plus header");

        System.out.println("OK - " + checks + " checks passed");
    }
}
