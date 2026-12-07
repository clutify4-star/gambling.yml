package dev.royalcasino.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.ToLongFunction;
import java.util.random.RandomGenerator;

/**
 * All casino rules and bookkeeping, with no Minecraft dependency. Every public method is
 * synchronized, so the game thread and any async task can share one instance safely.
 * Coins are purely virtual: there is no deposit, withdrawal or cash-out anywhere in this class.
 */
public final class CasinoService {
    public static final long MS_PER_DAY = 86_400_000L;

    private Config config;
    private final Map<UUID, PlayerData> players = new LinkedHashMap<>();
    private final Map<UUID, Blackjack> blackjack = new HashMap<>();
    private final Map<UUID, VideoPoker> poker = new HashMap<>();
    private final Map<UUID, List<Roulette.Bet>> table = new LinkedHashMap<>();
    private long spinAtMs = -1;

    private final RandomGenerator rng;
    private final LongSupplier clock;
    private final Path dataFile;
    private final Path configFile;

    public CasinoService(Path dataFile, Path configFile, RandomGenerator rng, LongSupplier clock) {
        this.dataFile = dataFile;
        this.configFile = configFile;
        this.rng = rng;
        this.clock = clock;
        this.config = Config.load(configFile);
    }

    // ------------------------------------------------------------------ lifecycle

    public synchronized void load() throws IOException {
        players.clear();
        players.putAll(Store.load(dataFile));
    }

    public synchronized void save() throws IOException {
        Store.save(dataFile, players);
    }

    public synchronized void saveConfig() throws IOException {
        config.save(configFile);
    }

    public synchronized void reloadConfig() {
        config = Config.load(configFile);
    }

    /** Refunds every stake that is still on a live table, so nothing is lost when the server stops. */
    public synchronized void shutdown() throws IOException {
        for (var e : blackjack.entrySet()) {
            PlayerData p = players.get(e.getKey());
            if (p != null && !e.getValue().isFinished()) p.balance += e.getValue().bet();
        }
        for (var e : poker.entrySet()) {
            PlayerData p = players.get(e.getKey());
            if (p != null && !e.getValue().isDrawn()) p.balance += e.getValue().bet();
        }
        for (var e : table.entrySet()) {
            PlayerData p = players.get(e.getKey());
            if (p != null) for (Roulette.Bet b : e.getValue()) p.balance += b.amount();
        }
        blackjack.clear();
        poker.clear();
        table.clear();
        spinAtMs = -1;
        save();
    }

    public synchronized Config config() { return config; }

    // ------------------------------------------------------------------ players

    public synchronized PlayerData player(UUID id, String name) {
        PlayerData p = players.get(id);
        if (p == null) {
            p = new PlayerData(id, name, config.startingBalance);
            players.put(id, p);
        } else if (!p.name.equals(name)) {
            p.name = name;
        }
        return p;
    }

    private long today() { return Math.floorDiv(clock.getAsLong(), MS_PER_DAY); }

    public synchronized List<Line> balance(UUID id, String name) {
        PlayerData p = player(id, name);
        return List.of(Line.gold("Balance: " + fmt(p.balance) + " coins"));
    }

    public synchronized List<Line> daily(UUID id, String name) {
        PlayerData p = player(id, name);
        if (p.banned) return List.of(Line.error("You are banned from the casino."));
        long today = today();
        if (p.lastDailyDay == today) return List.of(Line.error("You already claimed today's coins. Come back tomorrow!"));
        p.streak = (p.lastDailyDay == today - 1) ? p.streak + 1 : 1;
        p.lastDailyDay = today;
        long reward = config.dailyBase + config.dailyStreakBonus * Math.min(p.streak - 1, config.dailyStreakCap);
        p.balance += reward;
        return List.of(
            Line.win("Daily reward: +" + fmt(reward) + " coins (streak: " + p.streak + " day" + (p.streak == 1 ? "" : "s") + ")"),
            Line.gold("Balance: " + fmt(p.balance) + " coins"));
    }

    // ------------------------------------------------------------------ bet validation / settlement

    private Line checkBet(PlayerData p, GameType g, long bet) {
        if (p.banned) return Line.error("You are banned from the casino.");
        if (!config.isEnabled(g)) return Line.error(g.id + " is currently disabled.");
        if (bet < config.minBet(g) || bet > config.maxBet(g))
            return Line.error("Bet must be between " + fmt(config.minBet(g)) + " and " + fmt(config.maxBet(g)) + " coins.");
        if (bet > p.balance) return Line.error("Not enough coins (you have " + fmt(p.balance) + ").");
        return null;
    }

    /** Pays out a finished round and updates stats and challenges. */
    private void settle(PlayerData p, long staked, long returned, List<Line> out) {
        p.balance += returned;
        p.totalWagered += staked;
        p.totalReturned += returned;
        p.gamesPlayed++;
        long profit = returned - staked;
        if (profit > p.biggestWin) p.biggestWin = profit;
        bump(p, "wagered", staked, out);
    }

    // ------------------------------------------------------------------ slots

    public synchronized List<Line> slots(UUID id, String name, String machineId, long bet) {
        PlayerData p = player(id, name);
        Slots.Machine m = Slots.Machine.byId(machineId);
        if (m == null) return List.of(Line.error("Unknown machine. Try: classic, goldrush, diamond"));
        Line err = checkBet(p, GameType.SLOTS, bet);
        if (err != null) return List.of(err);

        p.balance -= bet;
        Slots.Spin spin = m.spin(rng);
        long returned = bet * spin.multiplier();
        List<Line> out = new ArrayList<>();
        out.add(Line.header(m.displayName));
        out.add(Line.info(spin.reelText()));
        if (spin.isJackpot()) out.add(Line.gold("*** JACKPOT! *** Three diamonds!"));
        if (returned > 0) out.add(Line.win("You win " + fmt(returned) + " coins (x" + spin.multiplier() + ")"));
        else out.add(Line.lose("No win. -" + fmt(bet) + " coins"));
        settle(p, bet, returned, out);
        bump(p, "spins", 1, out);
        if (spin.multiplier() >= 10) bump(p, "big_slot", 1, out);
        out.add(Line.gold("Balance: " + fmt(p.balance) + " coins"));
        return out;
    }

    public synchronized List<Line> paytable(String machineId) {
        Slots.Machine m = Slots.Machine.byId(machineId);
        if (m == null) return List.of(Line.error("Unknown machine. Try: classic, goldrush, diamond"));
        List<Line> out = new ArrayList<>();
        out.add(Line.header(m.displayName + " paytable"));
        for (Slots.Symbol s : Slots.Symbol.values())
            out.add(Line.info("3x " + s.label + " pays x" + m.tripleMultiplier(s)));
        out.add(Line.info("Exactly 2 cherries pays x" + m.pairCherryMultiplier()));
        out.add(Line.info(String.format(Locale.ROOT, "Return to player: %.2f%%   Hit frequency: %.1f%%",
            m.exactRtp() * 100, m.hitFrequency() * 100)));
        return out;
    }

    // ------------------------------------------------------------------ roulette (shared table)

    public synchronized List<Line> rouletteBet(UUID id, String name, Roulette.Kind kind, int number, long amount) {
        PlayerData p = player(id, name);
        if (kind == Roulette.Kind.STRAIGHT && (number < 0 || number > 36))
            return List.of(Line.error("Pick a number from 0 to 36."));
        Line err = checkBet(p, GameType.ROULETTE, amount);
        if (err != null) return List.of(err);

        p.balance -= amount;
        Roulette.Bet bet = new Roulette.Bet(kind, number, amount);
        table.computeIfAbsent(id, k -> new ArrayList<>()).add(bet);
        long now = clock.getAsLong();
        if (spinAtMs < 0) spinAtMs = now + config.rouletteIntervalSeconds * 1000L;
        List<Line> out = new ArrayList<>();
        out.add(Line.info("Bet placed: " + fmt(amount) + " on " + bet.describe()));
        out.add(Line.info("The wheel spins in " + Math.max(0, (spinAtMs - now + 999) / 1000) + "s."));
        bump(p, "roulette", 1, out);
        return out;
    }

    public synchronized List<Line> rouletteTable() {
        if (table.isEmpty()) return List.of(Line.info("The roulette table is empty. Place a bet to start a round."));
        long now = clock.getAsLong();
        List<Line> out = new ArrayList<>();
        out.add(Line.header("Roulette table - spins in " + Math.max(0, (spinAtMs - now + 999) / 1000) + "s"));
        for (var e : table.entrySet()) {
            PlayerData p = players.get(e.getKey());
            long total = e.getValue().stream().mapToLong(Roulette.Bet::amount).sum();
            out.add(Line.info((p == null ? "?" : p.name) + ": " + e.getValue().size() + " bet(s), " + fmt(total) + " coins"));
        }
        return out;
    }

    public record PlayerResult(UUID id, String name, long staked, long returned) {}
    public record RouletteRound(int pocket, List<PlayerResult> results) {
        public String headline() {
            return "Roulette: the ball lands on " + pocket + " (" + Roulette.colourName(pocket) + ")";
        }
    }

    /** Call regularly from the server tick. Returns the finished round, or null if none is due. */
    public synchronized RouletteRound tickRoulette() {
        if (spinAtMs < 0 || clock.getAsLong() < spinAtMs) return null;
        int pocket = rng.nextInt(37);
        List<PlayerResult> results = new ArrayList<>();
        for (var e : table.entrySet()) {
            PlayerData p = players.get(e.getKey());
            if (p == null) continue;
            long staked = 0, returned = 0;
            for (Roulette.Bet b : e.getValue()) {
                staked += b.amount();
                returned += Roulette.payout(b, pocket);
            }
            settle(p, staked, returned, new ArrayList<>());
            results.add(new PlayerResult(p.id, p.name, staked, returned));
        }
        table.clear();
        spinAtMs = -1;
        return new RouletteRound(pocket, results);
    }

    // ------------------------------------------------------------------ blackjack

    public synchronized List<Line> blackjackStart(UUID id, String name, long bet) {
        PlayerData p = player(id, name);
        Blackjack live = blackjack.get(id);
        if (live != null && !live.isFinished()) return List.of(Line.error("Finish your current hand first (hit / stand / double)."));
        Line err = checkBet(p, GameType.BLACKJACK, bet);
        if (err != null) return List.of(err);
        p.balance -= bet;
        Blackjack game = new Blackjack(rng, bet);
        blackjack.put(id, game);
        List<Line> out = new ArrayList<>();
        if (game.isFinished()) {
            out.addAll(finishBlackjack(p, game));
        } else {
            out.addAll(describeHand(game, false));
            out.add(Line.info("hit, stand" + (game.canDouble() && p.balance >= game.bet() ? ", or double" : "")));
        }
        return out;
    }

    public synchronized List<Line> blackjackHit(UUID id, String name) {
        return blackjackAction(id, name, "hit");
    }

    public synchronized List<Line> blackjackStand(UUID id, String name) {
        return blackjackAction(id, name, "stand");
    }

    public synchronized List<Line> blackjackDouble(UUID id, String name) {
        return blackjackAction(id, name, "double");
    }

    private List<Line> blackjackAction(UUID id, String name, String action) {
        PlayerData p = player(id, name);
        Blackjack g = blackjack.get(id);
        if (g == null || g.isFinished()) return List.of(Line.error("You have no live blackjack hand. Start one with /casino blackjack bet <amount>."));
        switch (action) {
            case "hit" -> g.hit();
            case "stand" -> g.stand();
            case "double" -> {
                if (!g.canDouble()) return List.of(Line.error("You can only double on your first two cards."));
                if (p.balance < g.bet()) return List.of(Line.error("Not enough coins to double (need " + fmt(g.bet()) + " more)."));
                p.balance -= g.bet();       // the extra stake; Blackjack#doubleDown doubles its own bet field
                g.doubleDown();
            }
            default -> throw new IllegalArgumentException(action);
        }
        if (g.isFinished()) return finishBlackjack(p, g);
        List<Line> out = new ArrayList<>(describeHand(g, false));
        out.add(Line.info("hit or stand"));
        return out;
    }

    private List<Line> finishBlackjack(PlayerData p, Blackjack g) {
        List<Line> out = new ArrayList<>(describeHand(g, true));
        long returned = g.payout();
        long staked = g.bet();
        switch (g.outcome()) {
            case BLACKJACK -> out.add(Line.gold("BLACKJACK! Pays 3:2 - you win " + fmt(returned) + " coins"));
            case WIN -> out.add(Line.win("You win " + fmt(returned) + " coins"));
            case PUSH -> out.add(Line.info("Push - your bet is returned."));
            case LOSE -> out.add(Line.lose("Dealer wins. -" + fmt(staked) + " coins"));
            case BUST -> out.add(Line.lose("Bust! -" + fmt(staked) + " coins"));
        }
        settle(p, staked, returned, out);
        if (g.outcome() == Blackjack.Outcome.WIN || g.outcome() == Blackjack.Outcome.BLACKJACK) bump(p, "bj_wins", 1, out);
        out.add(Line.gold("Balance: " + fmt(p.balance) + " coins"));
        blackjack.remove(p.id);
        return out;
    }

    private List<Line> describeHand(Blackjack g, boolean revealDealer) {
        List<Line> out = new ArrayList<>();
        out.add(Line.header("Blackjack - bet " + fmt(g.bet())));
        out.add(Line.info("You:    " + Blackjack.show(g.playerHand()) + "  (" + Blackjack.value(g.playerHand()) + ")"));
        if (revealDealer)
            out.add(Line.info("Dealer: " + Blackjack.show(g.dealerHand()) + "  (" + Blackjack.value(g.dealerHand()) + ")"));
        else
            out.add(Line.info("Dealer: " + g.dealerUpCard() + " ??"));
        return out;
    }

    // ------------------------------------------------------------------ video poker

    public synchronized List<Line> pokerDeal(UUID id, String name, long bet) {
        PlayerData p = player(id, name);
        VideoPoker live = poker.get(id);
        if (live != null && !live.isDrawn()) return List.of(Line.error("Finish your current hand: /casino poker draw <holds>"));
        Line err = checkBet(p, GameType.POKER, bet);
        if (err != null) return List.of(err);
        p.balance -= bet;
        VideoPoker game = new VideoPoker(rng, bet);
        poker.put(id, game);
        return List.of(
            Line.header("Video Poker (Jacks or Better) - bet " + fmt(bet)),
            Line.info(VideoPoker.show(game.hand())),
            Line.info("Choose cards to keep: /casino poker draw 135   (0 = discard all, all = keep all)"));
    }

    public synchronized List<Line> pokerDraw(UUID id, String name, String holds) {
        PlayerData p = player(id, name);
        VideoPoker g = poker.get(id);
        if (g == null || g.isDrawn()) return List.of(Line.error("No hand dealt. Start with /casino poker deal <amount>."));
        boolean[] held;
        try {
            held = VideoPoker.parseHolds(holds);
        } catch (IllegalArgumentException e) {
            return List.of(Line.error(e.getMessage()));
        }
        VideoPoker.Rank rank = g.draw(held);
        long returned = g.payout();
        List<Line> out = new ArrayList<>();
        out.add(Line.header("Video Poker - result"));
        out.add(Line.info(VideoPoker.show(g.hand())));
        if (returned > 0) out.add(rank.multiplier >= 25 ? Line.gold(rank.label + "! You win " + fmt(returned) + " coins")
                                                         : Line.win(rank.label + ": you win " + fmt(returned) + " coins"));
        else out.add(Line.lose("No qualifying hand. -" + fmt(g.bet()) + " coins"));
        settle(p, g.bet(), returned, out);
        bump(p, "poker", 1, out);
        if (rank.multiplier >= VideoPoker.Rank.TWO_PAIR.multiplier) bump(p, "poker_good", 1, out);
        out.add(Line.gold("Balance: " + fmt(p.balance) + " coins"));
        poker.remove(id);
        return out;
    }

    public synchronized List<Line> pokerPaytable() {
        List<Line> out = new ArrayList<>();
        out.add(Line.header("Video Poker paytable (x bet)"));
        VideoPoker.Rank[] r = VideoPoker.Rank.values();
        for (int i = r.length - 1; i >= 1; i--) out.add(Line.info(r[i].label + ": x" + r[i].multiplier));
        return out;
    }

    // ------------------------------------------------------------------ challenges

    private void rollChallenges(PlayerData p) {
        long day = today();
        if (p.challengeDay != day) {
            p.challengeDay = day;
            p.progress.clear();
            p.claimed.clear();
        }
    }

    /** Adds to a stat and auto-awards any of today's challenges that just completed. */
    private void bump(PlayerData p, String stat, long amount, List<Line> out) {
        rollChallenges(p);
        p.progress.merge(stat, amount, Long::sum);
        for (Challenges.Def d : Challenges.forDay(p.challengeDay)) {
            if (!d.stat().equals(stat) || p.claimed.contains(d.id())) continue;
            if (p.progress.getOrDefault(stat, 0L) >= d.target()) {
                p.claimed.add(d.id());
                p.balance += d.reward();
                out.add(Line.gold("Challenge complete: " + d.text() + "  +" + fmt(d.reward()) + " coins"));
            }
        }
    }

    public synchronized List<Line> challenges(UUID id, String name) {
        PlayerData p = player(id, name);
        rollChallenges(p);
        List<Line> out = new ArrayList<>();
        out.add(Line.header("Today's challenges"));
        for (Challenges.Def d : Challenges.forDay(p.challengeDay)) {
            boolean done = p.claimed.contains(d.id());
            long have = Math.min(p.progress.getOrDefault(d.stat(), 0L), d.target());
            String text = d.text() + "  [" + (done ? "DONE" : fmt(have) + "/" + fmt(d.target())) + "]  reward " + fmt(d.reward());
            out.add(done ? Line.win(text) : Line.info(text));
        }
        return out;
    }

    // ------------------------------------------------------------------ stats and leaderboards

    public synchronized List<Line> stats(UUID id, String name) {
        PlayerData p = player(id, name);
        return List.of(
            Line.header("Stats for " + p.name),
            Line.info("Balance: " + fmt(p.balance) + "   Daily streak: " + p.streak),
            Line.info("Rounds played: " + fmt(p.gamesPlayed) + "   Total wagered: " + fmt(p.totalWagered)),
            Line.info("Total returned: " + fmt(p.totalReturned) + "   Net: " + (p.netProfit() >= 0 ? "+" : "") + fmt(p.netProfit())),
            Line.info("Biggest single win: " + fmt(p.biggestWin)));
    }

    public synchronized List<Line> leaderboard(String kind, int limit) {
        ToLongFunction<PlayerData> key;
        String title;
        switch (kind.toLowerCase(Locale.ROOT)) {
            case "balance" -> { key = x -> x.balance; title = "Richest players"; }
            case "biggest" -> { key = x -> x.biggestWin; title = "Biggest single wins"; }
            case "wagered" -> { key = x -> x.totalWagered; title = "Highest rollers (total wagered)"; }
            default -> { return List.of(Line.error("Boards: balance, biggest, wagered")); }
        }
        List<PlayerData> sorted = new ArrayList<>(players.values());
        sorted.removeIf(x -> x.banned);
        sorted.sort(Comparator.comparingLong(key).reversed());
        List<Line> out = new ArrayList<>();
        out.add(Line.header(title));
        for (int i = 0; i < Math.min(limit, sorted.size()); i++)
            out.add(Line.info((i + 1) + ". " + sorted.get(i).name + " - " + fmt(key.applyAsLong(sorted.get(i)))));
        if (sorted.isEmpty()) out.add(Line.info("Nobody has played yet."));
        return out;
    }

    // ------------------------------------------------------------------ admin

    public synchronized List<Line> adminAdjust(UUID id, String name, String mode, long amount) {
        PlayerData p = player(id, name);
        switch (mode) {
            case "give" -> p.balance += amount;
            case "take" -> p.balance = Math.max(0, p.balance - amount);
            case "set" -> p.balance = Math.max(0, amount);
            default -> throw new IllegalArgumentException(mode);
        }
        return List.of(Line.info(p.name + " now has " + fmt(p.balance) + " coins."));
    }

    public synchronized List<Line> adminBan(UUID id, String name, boolean banned) {
        PlayerData p = player(id, name);
        p.banned = banned;
        return List.of(Line.info(p.name + (banned ? " is now banned from" : " may play in") + " the casino."));
    }

    public synchronized List<Line> adminLimits(GameType g, long min, long max) {
        try {
            config.setLimits(g, min, max);
            saveConfig();
        } catch (IllegalArgumentException | IOException e) {
            return List.of(Line.error("Could not update limits: " + e.getMessage()));
        }
        return List.of(Line.info(g.id + " bets are now " + fmt(config.minBet(g)) + " - " + fmt(config.maxBet(g)) + " coins."));
    }

    public synchronized List<Line> adminEnable(GameType g, boolean on) {
        config.setEnabled(g, on);
        try { saveConfig(); } catch (IOException e) { return List.of(Line.error("Could not save config: " + e.getMessage())); }
        return List.of(Line.info(g.id + " is now " + (on ? "enabled" : "disabled") + "."));
    }

    // ------------------------------------------------------------------ misc

    public static String fmt(long n) { return String.format(Locale.ROOT, "%,d", n); }
}
