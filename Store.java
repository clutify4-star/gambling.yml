package dev.royalcasino.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tab-separated player database with atomic saves (write temp file, then move). */
public final class Store {
    private Store() {}

    public static void save(Path file, Map<UUID, PlayerData> players) throws IOException {
        Files.createDirectories(file.getParent());
        List<String> lines = new ArrayList<>();
        lines.add("#royalcasino-v1");
        for (PlayerData p : players.values()) {
            lines.add(String.join("\t",
                "P", p.id.toString(), clean(p.name), Long.toString(p.balance),
                Long.toString(p.lastDailyDay), Integer.toString(p.streak),
                Long.toString(p.totalWagered), Long.toString(p.totalReturned),
                Long.toString(p.biggestWin), Long.toString(p.gamesPlayed),
                Boolean.toString(p.banned), Long.toString(p.challengeDay),
                encodeProgress(p.progress), String.join(";", p.claimed)));
        }
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, lines, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static Map<UUID, PlayerData> load(Path file) throws IOException {
        Map<UUID, PlayerData> out = new LinkedHashMap<>();
        if (!Files.exists(file)) return out;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 14 || !f[0].equals("P")) continue;     // skip damaged lines instead of failing
            try {
                PlayerData p = new PlayerData(UUID.fromString(f[1]), f[2], Long.parseLong(f[3]));
                p.lastDailyDay = Long.parseLong(f[4]);
                p.streak = Integer.parseInt(f[5]);
                p.totalWagered = Long.parseLong(f[6]);
                p.totalReturned = Long.parseLong(f[7]);
                p.biggestWin = Long.parseLong(f[8]);
                p.gamesPlayed = Long.parseLong(f[9]);
                p.banned = Boolean.parseBoolean(f[10]);
                p.challengeDay = Long.parseLong(f[11]);
                decodeProgress(f[12], p);
                for (String c : f[13].split(";")) if (!c.isEmpty()) p.claimed.add(c);
                out.put(p.id, p);
            } catch (RuntimeException badLine) {
                // ignore this record; the rest of the database still loads
            }
        }
        return out;
    }

    private static String clean(String s) { return s.replace('\t', ' ').replace('\n', ' '); }

    private static String encodeProgress(Map<String, Long> m) {
        List<String> parts = new ArrayList<>();
        m.forEach((k, v) -> parts.add(k + "=" + v));
        return String.join(";", parts);
    }

    private static void decodeProgress(String s, PlayerData p) {
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) p.progress.put(part.substring(0, eq), Long.parseLong(part.substring(eq + 1)));
        }
    }
}
