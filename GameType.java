package dev.royalcasino.core;

public enum GameType {
    SLOTS("slots"), ROULETTE("roulette"), BLACKJACK("blackjack"), POKER("poker");

    public final String id;
    GameType(String id) { this.id = id; }

    public static GameType byId(String id) {
        for (GameType g : values()) if (g.id.equalsIgnoreCase(id)) return g;
        return null;
    }
}
