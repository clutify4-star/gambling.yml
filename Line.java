package dev.royalcasino.core;

/** One line of output from the game core. The NeoForge layer maps {@link Kind} to chat colours. */
public record Line(Kind kind, String text) {
    public enum Kind { HEADER, INFO, WIN, LOSE, GOLD, ERROR }

    public static Line header(String t) { return new Line(Kind.HEADER, t); }
    public static Line info(String t)   { return new Line(Kind.INFO, t); }
    public static Line win(String t)    { return new Line(Kind.WIN, t); }
    public static Line lose(String t)   { return new Line(Kind.LOSE, t); }
    public static Line gold(String t)   { return new Line(Kind.GOLD, t); }
    public static Line error(String t)  { return new Line(Kind.ERROR, t); }
}
