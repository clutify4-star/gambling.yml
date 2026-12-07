package dev.royalcasino.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;

/** Admin-editable settings, persisted as a plain .properties file. */
public final class Config {
    public long startingBalance = 1000;
    public long dailyBase = 500;
    public long dailyStreakBonus = 100;
    public int dailyStreakCap = 7;
    public long globalMinBet = 1;
    public long globalMaxBet = 100_000;
    public int rouletteIntervalSeconds = 30;
    public int autosaveSeconds = 120;

    private final Map<GameType, long[]> limits = new EnumMap<>(GameType.class);   // {min, max}
    private final Map<GameType, Boolean> enabled = new EnumMap<>(GameType.class);

    public Config() {
        limits.put(GameType.SLOTS,     new long[]{10, 5_000});
        limits.put(GameType.ROULETTE,  new long[]{10, 10_000});
        limits.put(GameType.BLACKJACK, new long[]{25, 10_000});
        limits.put(GameType.POKER,     new long[]{10, 2_500});
        for (GameType g : GameType.values()) enabled.put(g, true);
    }

    public long minBet(GameType g) { return Math.max(globalMinBet, limits.get(g)[0]); }
    public long maxBet(GameType g) { return Math.min(globalMaxBet, limits.get(g)[1]); }
    public boolean isEnabled(GameType g) { return enabled.get(g); }
    public void setEnabled(GameType g, boolean on) { enabled.put(g, on); }

    public void setLimits(GameType g, long min, long max) {
        if (min < 1 || max < min) throw new IllegalArgumentException("need 1 <= min <= max");
        limits.put(g, new long[]{min, max});
    }

    public void save(Path file) throws IOException {
        Properties p = new Properties();
        p.setProperty("startingBalance", Long.toString(startingBalance));
        p.setProperty("dailyBase", Long.toString(dailyBase));
        p.setProperty("dailyStreakBonus", Long.toString(dailyStreakBonus));
        p.setProperty("dailyStreakCap", Integer.toString(dailyStreakCap));
        p.setProperty("globalMinBet", Long.toString(globalMinBet));
        p.setProperty("globalMaxBet", Long.toString(globalMaxBet));
        p.setProperty("rouletteIntervalSeconds", Integer.toString(rouletteIntervalSeconds));
        p.setProperty("autosaveSeconds", Integer.toString(autosaveSeconds));
        for (GameType g : GameType.values()) {
            p.setProperty(g.id + ".min", Long.toString(limits.get(g)[0]));
            p.setProperty(g.id + ".max", Long.toString(limits.get(g)[1]));
            p.setProperty(g.id + ".enabled", Boolean.toString(enabled.get(g)));
        }
        Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "Royal Casino configuration (virtual coins only)");
        }
    }

    /** Loads the file if present; missing or malformed keys keep their defaults. */
    public static Config load(Path file) {
        Config c = new Config();
        if (!Files.exists(file)) return c;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException e) {
            return c;
        }
        c.startingBalance = num(p, "startingBalance", c.startingBalance, 0, 1_000_000_000L);
        c.dailyBase = num(p, "dailyBase", c.dailyBase, 0, 1_000_000_000L);
        c.dailyStreakBonus = num(p, "dailyStreakBonus", c.dailyStreakBonus, 0, 1_000_000_000L);
        c.dailyStreakCap = (int) num(p, "dailyStreakCap", c.dailyStreakCap, 0, 365);
        c.globalMinBet = num(p, "globalMinBet", c.globalMinBet, 1, 1_000_000_000L);
        c.globalMaxBet = num(p, "globalMaxBet", c.globalMaxBet, c.globalMinBet, 1_000_000_000L);
        c.rouletteIntervalSeconds = (int) num(p, "rouletteIntervalSeconds", c.rouletteIntervalSeconds, 5, 600);
        c.autosaveSeconds = (int) num(p, "autosaveSeconds", c.autosaveSeconds, 10, 3600);
        for (GameType g : GameType.values()) {
            long min = num(p, g.id + ".min", c.limits.get(g)[0], 1, 1_000_000_000L);
            long max = num(p, g.id + ".max", c.limits.get(g)[1], min, 1_000_000_000L);
            c.limits.put(g, new long[]{min, max});
            c.enabled.put(g, Boolean.parseBoolean(p.getProperty(g.id + ".enabled", "true")));
        }
        return c;
    }

    private static long num(Properties p, String key, long def, long lo, long hi) {
        String s = p.getProperty(key);
        if (s == null) return def;
        try {
            long v = Long.parseLong(s.trim());
            return Math.max(lo, Math.min(hi, v));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
