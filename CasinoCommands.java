package dev.royalcasino.mod;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.royalcasino.core.CasinoService;
import dev.royalcasino.core.GameType;
import dev.royalcasino.core.Line;
import dev.royalcasino.core.Roulette;
import dev.royalcasino.core.Slots;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** The whole player-facing interface: /casino ... (alias /cs). */
final class CasinoCommands {
    private CasinoCommands() {}

    /** Plays a game action for the calling player and prints the result. */
    @FunctionalInterface
    private interface Action {
        List<Line> run(CasinoService svc, ServerPlayer p, CommandContext<CommandSourceStack> ctx);
    }

    static void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("casino")
            .executes(ctx -> help(ctx))
            .then(Commands.literal("help").executes(ctx -> help(ctx)))
            .then(Commands.literal("balance").executes(player((s, p, c) -> s.balance(p.getUUID(), name(p)))))
            .then(Commands.literal("daily").executes(player((s, p, c) -> s.daily(p.getUUID(), name(p)))))
            .then(Commands.literal("stats").executes(player((s, p, c) -> s.stats(p.getUUID(), name(p)))))
            .then(Commands.literal("challenges").executes(player((s, p, c) -> s.challenges(p.getUUID(), name(p)))))
            .then(top())
            .then(slots())
            .then(roulette())
            .then(blackjack())
            .then(poker())
            .then(admin());
        d.register(root);
        d.register(Commands.literal("cs").redirect(d.getRoot().getChild("casino")));
    }

    // ------------------------------------------------------------------ games

    private static ArgumentBuilder<CommandSourceStack, ?> slots() {
        LiteralArgumentBuilder<CommandSourceStack> n = Commands.literal("slots");
        for (Slots.Machine m : Slots.Machine.values()) {
            n.then(Commands.literal(m.id)
                .then(Commands.literal("paytable").executes(player((s, p, c) -> s.paytable(m.id))))
                .then(Commands.argument("bet", LongArgumentType.longArg(1))
                    .executes(player((s, p, c) -> s.slots(p.getUUID(), name(p), m.id, LongArgumentType.getLong(c, "bet"))))));
        }
        return n;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> roulette() {
        LiteralArgumentBuilder<CommandSourceStack> n = Commands.literal("roulette")
            .then(Commands.literal("table").executes(player((s, p, c) -> s.rouletteTable())));
        for (Roulette.Kind k : Roulette.Kind.values()) {
            if (k == Roulette.Kind.STRAIGHT) {
                n.then(Commands.literal("number")
                    .then(Commands.argument("pocket", IntegerArgumentType.integer(0, 36))
                        .then(Commands.argument("bet", LongArgumentType.longArg(1))
                            .executes(player((s, p, c) -> s.rouletteBet(p.getUUID(), name(p), k,
                                IntegerArgumentType.getInteger(c, "pocket"), LongArgumentType.getLong(c, "bet")))))));
            } else {
                n.then(Commands.literal(k.id)
                    .then(Commands.argument("bet", LongArgumentType.longArg(1))
                        .executes(player((s, p, c) -> s.rouletteBet(p.getUUID(), name(p), k, 0, LongArgumentType.getLong(c, "bet"))))));
            }
        }
        return n;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> blackjack() {
        return Commands.literal("blackjack")
            .then(Commands.literal("bet").then(Commands.argument("bet", LongArgumentType.longArg(1))
                .executes(player((s, p, c) -> s.blackjackStart(p.getUUID(), name(p), LongArgumentType.getLong(c, "bet"))))))
            .then(Commands.literal("hit").executes(player((s, p, c) -> s.blackjackHit(p.getUUID(), name(p)))))
            .then(Commands.literal("stand").executes(player((s, p, c) -> s.blackjackStand(p.getUUID(), name(p)))))
            .then(Commands.literal("double").executes(player((s, p, c) -> s.blackjackDouble(p.getUUID(), name(p)))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> poker() {
        return Commands.literal("poker")
            .then(Commands.literal("paytable").executes(player((s, p, c) -> s.pokerPaytable())))
            .then(Commands.literal("deal").then(Commands.argument("bet", LongArgumentType.longArg(1))
                .executes(player((s, p, c) -> s.pokerDeal(p.getUUID(), name(p), LongArgumentType.getLong(c, "bet"))))))
            .then(Commands.literal("draw").then(Commands.argument("holds", StringArgumentType.word())
                .executes(player((s, p, c) -> s.pokerDraw(p.getUUID(), name(p), StringArgumentType.getString(c, "holds"))))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> top() {
        LiteralArgumentBuilder<CommandSourceStack> n = Commands.literal("top")
            .executes(player((s, p, c) -> s.leaderboard("balance", 10)));
        for (String board : new String[]{"balance", "biggest", "wagered"})
            n.then(Commands.literal(board).executes(player((s, p, c) -> s.leaderboard(board, 10))));
        return n;
    }

    // ------------------------------------------------------------------ admin (operators only)

    private static ArgumentBuilder<CommandSourceStack, ?> admin() {
        LiteralArgumentBuilder<CommandSourceStack> n = Commands.literal("admin")
            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));

        for (String mode : new String[]{"give", "take", "set"}) {
            n.then(Commands.literal(mode)
                .then(Commands.argument("target", EntityArgument.player())
                    .then(Commands.argument("amount", LongArgumentType.longArg(0))
                        .executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                            return send(ctx, service().adminAdjust(t.getUUID(), name(t), mode, LongArgumentType.getLong(ctx, "amount")));
                        }))));
        }
        for (boolean ban : new boolean[]{true, false}) {
            n.then(Commands.literal(ban ? "ban" : "unban")
                .then(Commands.argument("target", EntityArgument.player())
                    .executes(ctx -> {
                        ServerPlayer t = EntityArgument.getPlayer(ctx, "target");
                        return send(ctx, service().adminBan(t.getUUID(), name(t), ban));
                    })));
        }
        LiteralArgumentBuilder<CommandSourceStack> limit = Commands.literal("limit");
        LiteralArgumentBuilder<CommandSourceStack> enable = Commands.literal("enable");
        LiteralArgumentBuilder<CommandSourceStack> disable = Commands.literal("disable");
        for (GameType g : GameType.values()) {
            limit.then(Commands.literal(g.id)
                .then(Commands.argument("min", LongArgumentType.longArg(1))
                    .then(Commands.argument("max", LongArgumentType.longArg(1))
                        .executes(ctx -> send(ctx, service().adminLimits(g,
                            LongArgumentType.getLong(ctx, "min"), LongArgumentType.getLong(ctx, "max")))))));
            enable.then(Commands.literal(g.id).executes(ctx -> send(ctx, service().adminEnable(g, true))));
            disable.then(Commands.literal(g.id).executes(ctx -> send(ctx, service().adminEnable(g, false))));
        }
        n.then(limit).then(enable).then(disable);
        n.then(Commands.literal("reload").executes(ctx -> {
            service().reloadConfig();
            return send(ctx, List.of(Line.info("Casino config reloaded.")));
        }));
        return n;
    }

    // ------------------------------------------------------------------ plumbing

    private static CasinoService service() { return RoyalCasinoMod.service(); }

    private static String name(ServerPlayer p) { return p.getName().getString(); }

    private static com.mojang.brigadier.Command<CommandSourceStack> player(Action action) {
        return ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            return send(ctx, action.run(service(), p, ctx));
        };
    }

    private static int send(CommandContext<CommandSourceStack> ctx, List<Line> lines) {
        boolean failed = false;
        for (Line l : lines) {
            Component msg = style(l);
            if (l.kind() == Line.Kind.ERROR) { ctx.getSource().sendFailure(msg); failed = true; }
            else ctx.getSource().sendSuccess(() -> msg, false);
        }
        return failed ? 0 : 1;
    }

    static Component style(Line l) {
        ChatFormatting colour = switch (l.kind()) {
            case HEADER -> ChatFormatting.AQUA;
            case INFO -> ChatFormatting.WHITE;
            case WIN -> ChatFormatting.GREEN;
            case LOSE -> ChatFormatting.RED;
            case GOLD -> ChatFormatting.GOLD;
            case ERROR -> ChatFormatting.RED;
        };
        return Component.literal(l.text()).withStyle(colour);
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        return send(ctx, List.of(
            Line.header("Royal Casino - virtual coins only, no real money"),
            Line.info("/casino balance | daily | stats | challenges | top [balance|biggest|wagered]"),
            Line.info("/casino slots <classic|goldrush|diamond> <bet>   (add 'paytable' instead of a bet)"),
            Line.info("/casino roulette <red|black|odd|even|low|high|dozen1-3|col1-3> <bet>"),
            Line.info("/casino roulette number <0-36> <bet>   |   /casino roulette table"),
            Line.info("/casino blackjack bet <amount>, then hit | stand | double"),
            Line.info("/casino poker deal <bet>, then /casino poker draw <holds e.g. 135>"),
            Line.info("Alias: /cs")));
    }
}
