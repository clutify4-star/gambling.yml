package dev.royalcasino.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Everything the casino remembers about one player. All amounts are virtual coins. */
public final class PlayerData {
    public final UUID id;
    public String name;
    public long balance;
    public long lastDailyDay = -1;
    public int streak;
    public long totalWagered;
    public long totalReturned;
    public long biggestWin;       // largest single-round profit
    public long gamesPlayed;
    public boolean banned;

    /** Challenge state for {@link #challengeDay}; reset automatically when the day rolls over. */
    public long challengeDay = -1;
    public final Map<String, Long> progress = new HashMap<>();
    public final Set<String> claimed = new HashSet<>();

    public PlayerData(UUID id, String name, long balance) {
        this.id = id;
        this.name = name;
        this.balance = balance;
    }

    public long netProfit() { return totalReturned - totalWagered; }
}
