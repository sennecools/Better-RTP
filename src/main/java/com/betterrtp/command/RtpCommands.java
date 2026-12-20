package com.betterrtp.command;

import com.betterrtp.config.ConfigStore;
import com.betterrtp.core.Destination;
import com.betterrtp.mc.Catalog;
import com.betterrtp.mc.Controller;
import com.betterrtp.ui.Menus;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.Optional;
import java.util.function.Supplier;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class RtpCommands {
    private static final Logger LOGGER = LogUtils.getLogger();

    private RtpCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ConfigStore config,
                                Supplier<Controller> controller) {
        if (CommandClaim.claim(dispatcher, "rtp", config.get().overrideRtp())) {
            dispatcher.register(travel("rtp", controller));
        } else {
            LOGGER.info("/rtp belongs to another mod and overrideRtp is off; use /betterrtp instead");
        }
        dispatcher.register(travel("betterrtp", controller)
                .then(literal("reload")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> reload(context.getSource(), config))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> travel(String name, Supplier<Controller> controller) {
        return literal(name)
                .executes(context -> {
                    Menus.open(context.getSource().getPlayerOrException(), controller.get());
                    return 1;
                })
                .then(literal("cancel")
                        .executes(context -> cancel(context.getSource(), controller.get())))
                .then(literal("random")
                        .executes(context -> start(context.getSource(), controller.get(), Destination.random())))
                .then(targeted("biome", Destination.Kind.BIOME, controller))
                .then(targeted("structure", Destination.Kind.STRUCTURE, controller));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> targeted(String name, Destination.Kind kind,
                                                                       Supplier<Controller> controller) {
        return literal(name)
                .then(argument("id", ResourceLocationArgument.id())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                Catalog.entries(context.getSource().getLevel(), kind).stream()
                                        .filter(destination -> !controller.get().settings().blocked(destination))
                                        .map(destination -> ResourceLocation.parse(destination.id())),
                                builder))
                        .executes(context -> startTarget(context, name, kind, controller.get())));
    }

    private static int startTarget(CommandContext<CommandSourceStack> context, String name, Destination.Kind kind,
                                   Controller controller) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String id = ResourceLocationArgument.getId(context, "id").toString();
        Optional<Destination> destination = Catalog.entries(source.getPlayerOrException().serverLevel(), kind).stream()
                .filter(entry -> entry.id().equals(id))
                .findFirst();
        if (destination.isEmpty()) {
            source.sendFailure(Component.literal("There is no " + name + " " + id + " in this dimension."));
            return 0;
        }
        return start(source, controller, destination.get());
    }

    private static int start(CommandSourceStack source, Controller controller, Destination destination)
            throws CommandSyntaxException {
        if (controller.settings().blocked(destination)) {
            source.sendFailure(Component.literal(destination.name() + " is disabled on this server."));
            return 0;
        }
        controller.start(source.getPlayerOrException(), destination);
        return 1;
    }

    private static int cancel(CommandSourceStack source, Controller controller) throws CommandSyntaxException {
        if (controller.cancel(source.getPlayerOrException())) {
            return 1;
        }
        source.sendFailure(Component.literal("You have no teleport in progress."));
        return 0;
    }

    private static int reload(CommandSourceStack source, ConfigStore config) {
        try {
            config.reload();
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.error("Could not reload the Better-RTP config", e);
            source.sendFailure(Component.literal("Config not reloaded, previous settings kept: " + e.getMessage()));
            return 0;
        }
        Catalog.reload(source.getServer(), config.get().iconOverrides());
        source.sendSuccess(() -> Component.literal("Better-RTP config reloaded."), true);
        return 1;
    }
}
