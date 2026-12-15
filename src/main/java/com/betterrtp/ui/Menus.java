package com.betterrtp.ui;

import com.betterrtp.core.Destination;
import com.betterrtp.mc.Catalog;
import com.betterrtp.mc.Controller;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;

import java.util.List;
import java.util.stream.Stream;

public final class Menus {
    private Menus() {
    }

    public static void open(ServerPlayer p, Controller controller) {
        hub(p, controller, null);
    }

    static void hub(ServerPlayer player, Controller controller, Listing listing) {
        present(player, Component.literal("RTP Hub"),
                (id, inventory, viewer) -> new HubMenu(id, inventory, controller, listing));
    }

    static void search(ServerPlayer player, Controller controller, String query) {
        present(player, Component.literal("Search destinations"),
                (id, inventory, viewer) -> new SearchMenu(id, inventory, controller, query));
    }

    static List<Destination> everything(ServerPlayer player) {
        return Stream.of(Destination.Kind.BIOME, Destination.Kind.STRUCTURE)
                .flatMap(kind -> Catalog.entries(player.serverLevel(), kind).stream())
                .toList();
    }

    static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        player.playNotifySound(sound, SoundSource.MASTER, 0.5F, pitch);
    }

    // Replacing or closing a menu inside its own click packet would apply the slot predictions to the next one.
    static void later(ServerPlayer player, AbstractContainerMenu menu, Runnable task) {
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (player.containerMenu == menu && !player.hasDisconnected()) {
                task.run();
            }
        }));
    }

    private static void present(ServerPlayer player, Component title, MenuConstructor constructor) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return title;
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player viewer) {
                return constructor.createMenu(containerId, inventory, viewer);
            }

            // Without a close packet the client keeps the cursor where it is.
            @Override
            public boolean shouldTriggerClientSideContainerClosingOnOpen() {
                return false;
            }
        });
    }
}
