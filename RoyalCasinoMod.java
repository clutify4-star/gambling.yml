package dev.royalcasino.mod;

import dev.royalcasino.core.CasinoService;
import dev.royalcasino.core.Line;
import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Royal Casino - a virtual-coin casino for servers. Entry point: wires the pure-Java game core
 * ({@link CasinoService}) into NeoForge's command, lifecycle and tick events.
 * Coins have no real-world value and cannot be bought, sold or cashed out.
 */
@Mod(RoyalCasinoMod.MOD_ID)
public final class RoyalCasinoMod {
    public static final String MOD_ID = "royalcasino";
    static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static volatile CasinoService service;
    private int tickCounter;
    private long lastSaveMs;

    public RoyalCasinoMod(IEventBus modBus, ModContainer container) {
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
    }

    /** The live service; only valid while a server is running. */
    static CasinoService service() {
        CasinoService s = service;
        if (s == null) throw new IllegalStateException("Casino is not running");
        return s;
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CasinoCommands.register(event.getDispatcher());
    }

    private void onServerStarting(ServerStartingEvent event) {
        Path dataDir = FMLPaths.GAMEDIR.get().resolve("royalcasino");
        CasinoService s = new CasinoService(
            dataDir.resolve("players.tsv"),
            FMLPaths.CONFIGDIR.get().resolve("royalcasino.properties"),
            new SecureRandom(),
            System::currentTimeMillis);
        try {
            s.load();
            s.saveConfig();      // writes the default config on first run so admins can edit it
        } catch (IOException e) {
            LOG.error("Could not read casino data; starting with an empty database", e);
        }
        service = s;
        lastSaveMs = System.currentTimeMillis();
        LOG.info("Royal Casino ready (virtual coins only)");
    }

    private void onServerStopping(ServerStoppingEvent event) {
        CasinoService s = service;
        if (s == null) return;
        try {
            s.shutdown();        // refunds stakes still on a table, then saves
        } catch (IOException e) {
            LOG.error("Could not save casino data", e);
        }
        service = null;
    }

    private void onServerTick(ServerTickEvent.Post event) {
        CasinoService s = service;
        if (s == null || ++tickCounter < 20) return;     // once per second is plenty
        tickCounter = 0;

        CasinoService.RouletteRound round = s.tickRoulette();
        if (round != null) announceRound(event.getServer(), round);

        long now = System.currentTimeMillis();
        if (now - lastSaveMs >= s.config().autosaveSeconds * 1000L) {
            lastSaveMs = now;
            try {
                s.save();
            } catch (IOException e) {
                LOG.error("Autosave failed", e);
            }
        }
    }

    private static void announceRound(MinecraftServer server, CasinoService.RouletteRound round) {
        server.getPlayerList().broadcastSystemMessage(
            Component.literal("[Casino] " + round.headline()).withStyle(net.minecraft.ChatFormatting.GOLD), false);
        for (CasinoService.PlayerResult r : round.results()) {
            Line line = r.returned() > 0
                ? Line.win(r.name() + " wins " + CasinoService.fmt(r.returned()) + " coins")
                : Line.lose(r.name() + " loses " + CasinoService.fmt(r.staked()) + " coins");
            server.getPlayerList().broadcastSystemMessage(CasinoCommands.style(line), false);
        }
    }
}
