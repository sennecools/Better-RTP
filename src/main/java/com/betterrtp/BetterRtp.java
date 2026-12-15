package com.betterrtp;

import com.betterrtp.command.RtpCommands;
import com.betterrtp.config.ConfigStore;
import com.betterrtp.mc.Catalog;
import com.betterrtp.mc.Controller;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.io.UncheckedIOException;

@Mod(BetterRtp.MOD_ID)
public final class BetterRtp {
    public static final String MOD_ID = "betterrtp";

    private final ConfigStore config = new ConfigStore(FMLPaths.CONFIGDIR.get().resolve(MOD_ID + ".json"));
    // Only present while a server runs; commands register before that, so they read it through a supplier.
    private Controller controller;

    public BetterRtp() {
        loadConfig();
        IEventBus events = NeoForge.EVENT_BUS;
        // Lowest priority so that another mod's /rtp already exists when it is claimed.
        events.addListener(EventPriority.LOWEST, this::registerCommands);
        events.addListener(this::serverStarting);
        events.addListener(this::serverStarted);
        events.addListener(this::serverTick);
        events.addListener(this::serverStopping);
        events.addListener(this::playerLoggedOut);
        events.addListener(this::entityDamaged);
        // Lowest priority so that a death another mod cancels never reaches this listener.
        events.addListener(EventPriority.LOWEST, this::entityDied);
        events.addListener(this::datapackSync);
    }

    private void loadConfig() {
        try {
            config.reload();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the Better-RTP config", e);
        }
    }

    private void registerCommands(RegisterCommandsEvent event) {
        RtpCommands.register(event.getDispatcher(), config, () -> controller);
    }

    private void serverStarting(ServerStartingEvent event) {
        controller = new Controller(config);
    }

    // Registries and tags are complete only once the server has started.
    private void serverStarted(ServerStartedEvent event) {
        Catalog.reload(event.getServer(), config.get().iconOverrides());
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (controller != null) {
            controller.tick();
        }
    }

    private void serverStopping(ServerStoppingEvent event) {
        if (controller != null) {
            controller.close();
            controller = null;
        }
        Catalog.clear();
    }

    // A sync without a player follows a resource reload; a player join leaves the registries unchanged.
    private void datapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            Catalog.reload(event.getPlayerList().getServer(), config.get().iconOverrides());
        }
    }

    // Players are also logged out after ServerStoppingEvent, when the controller is already gone.
    private void playerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (controller != null && event.getEntity() instanceof ServerPlayer player) {
            controller.cancel(player);
        }
    }

    private void entityDamaged(LivingDamageEvent.Post event) {
        if (controller != null && event.getEntity() instanceof ServerPlayer player) {
            controller.damage(player);
        }
    }

    private void entityDied(LivingDeathEvent event) {
        if (controller != null && event.getEntity() instanceof ServerPlayer player) {
            controller.cancel(player);
        }
    }
}
