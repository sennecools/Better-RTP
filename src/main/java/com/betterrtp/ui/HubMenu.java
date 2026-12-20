package com.betterrtp.ui;

import com.betterrtp.config.Settings;
import com.betterrtp.core.ClickGuard;
import com.betterrtp.core.Destination;
import com.betterrtp.mc.Catalog;
import com.betterrtp.mc.Controller;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/** The hub and its lists, redrawn inside one chest screen whose items are only buttons. */
final class HubMenu extends ChestMenu {
    private static final Logger LOGGER = LoggerFactory.getLogger(HubMenu.class);
    private static final int ROWS = 6;
    private static final int SIZE = ROWS * 9;
    private static final int PER_PAGE = SIZE - 9;
    private static final int REFRESH_TICKS = 20;

    private final ServerPlayer player;
    private final Controller controller;
    private final ServerLevel level;
    private ClickGuard guard;
    private final Map<Integer, IntConsumer> buttons = new HashMap<>();
    private Listing listing;
    private String mod;
    private int page;
    private String balance;
    private int renderedAt;

    HubMenu(int containerId, Inventory inventory, Controller controller, Listing listing) {
        super(MenuType.GENERIC_9x6, containerId, inventory, new SimpleContainer(SIZE), ROWS);
        this.player = (ServerPlayer) inventory.player;
        this.controller = controller;
        this.level = player.serverLevel();
        this.guard = new ClickGuard(player.server.getTickCount());
        this.listing = listing;
        requestBalance();
        render();
    }

    private void requestBalance() {
        if (!controller.links().economy()) {
            return;
        }
        balance = "loading";
        controller.links().balance(player.getUUID()).whenCompleteAsync((text, error) -> {
            if (error != null) {
                LOGGER.error("Could not read the balance of {}", player.getUUID(), error);
            }
            balance = error == null ? text : "unavailable";
            if (player.containerMenu == this) {
                render();
            }
        }, player.server);
    }

    private void render() {
        renderedAt = player.server.getTickCount();
        buttons.clear();
        for (int slot = 0; slot < SIZE; slot++) {
            boolean border = listing == null ? slot < 9 || slot >= PER_PAGE : slot >= PER_PAGE;
            put(slot, Stacks.filler(border ? Items.CYAN_STAINED_GLASS_PANE : Items.GRAY_STAINED_GLASS_PANE));
        }
        if (listing == null) {
            drawHub();
        } else {
            drawList();
        }
    }

    private void drawHub() {
        put(4, status());
        Destination random = Destination.random();
        if (controller.settings().blocked(random)) {
            put(20, Stacks.of(Items.BARRIER, Stacks.text("Random teleport disabled", ChatFormatting.RED), List.of()));
        } else {
            button(20, Stacks.of(Stacks.item(random), Stacks.text("Random teleport", ChatFormatting.AQUA),
                    terms(random)), mouse -> start(random));
        }
        button(22, Stacks.of(Items.GRASS_BLOCK, Stacks.text("Biomes", ChatFormatting.GREEN),
                        List.of(Stacks.text("Pick the biome you land in", ChatFormatting.GRAY))),
                mouse -> browse(Destination.Kind.BIOME));
        button(24, Stacks.of(Items.CHISELED_STONE_BRICKS, Stacks.text("Structures", ChatFormatting.GOLD),
                        List.of(Stacks.text("Teleport near a structure", ChatFormatting.GRAY))),
                mouse -> browse(Destination.Kind.STRUCTURE));
        button(40, searchIcon(), mouse -> search(""));
        button(49, closeIcon(), mouse -> close());
    }

    private void drawList() {
        Settings settings = controller.settings();
        List<Destination> open = listing.entries().stream()
                .filter(destination -> !settings.blocked(destination))
                .sorted(Comparator.comparing((Destination destination) -> !namespace(destination).equals("minecraft"))
                        .thenComparing(HubMenu::namespace)
                        .thenComparing(Destination::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<String> mods = open.stream().map(HubMenu::namespace).distinct().toList();
        if (mod != null && !mods.contains(mod)) {
            mod = null;
        }
        List<Destination> shown = mod == null ? open
                : open.stream().filter(destination -> namespace(destination).equals(mod)).toList();
        Pages pages = Pages.of(shown.size(), PER_PAGE, page);
        page = pages.page();

        for (int index = pages.from(); index < pages.to(); index++) {
            Destination destination = shown.get(index);
            button(index - pages.from(), entry(destination), mouse -> start(destination));
        }
        if (shown.isEmpty()) {
            put(22, Stacks.of(Items.BARRIER, Stacks.text("Nothing to show", ChatFormatting.RED), List.of()));
        }

        button(45, Stacks.of(Items.OAK_DOOR, Stacks.text("Back", ChatFormatting.WHITE), List.of()), mouse -> back());
        button(46, searchIcon(), mouse -> search(listing.query()));
        if (page > 0) {
            button(48, Stacks.of(Items.ARROW, Stacks.text("Previous page", ChatFormatting.WHITE), List.of()),
                    mouse -> turn(-1));
        }
        put(49, pageInfo(pages, shown.size()));
        if (page < pages.count() - 1) {
            button(50, Stacks.of(Items.ARROW, Stacks.text("Next page", ChatFormatting.WHITE), List.of()),
                    mouse -> turn(1));
        }
        if (mods.size() > 1) {
            button(52, Stacks.of(Items.BOOKSHELF,
                            Stacks.text("Mod: " + (mod == null ? "All" : modName(mod)), ChatFormatting.LIGHT_PURPLE),
                            List.of(Stacks.text("Left click: next mod", ChatFormatting.GRAY),
                                    Stacks.text("Right click: previous mod", ChatFormatting.GRAY))),
                    mouse -> filter(mods, mouse == 0 ? 1 : -1));
        }
        button(53, closeIcon(), mouse -> close());
    }

    private ItemStack status() {
        List<Component> lore = new ArrayList<>();
        if (balance != null) {
            lore.add(Stacks.text("Balance: " + balance, ChatFormatting.YELLOW));
        }
        int playerLevel = controller.links().level(player.getUUID());
        if (playerLevel > 0) {
            lore.add(Stacks.text("Level: " + playerLevel, ChatFormatting.GREEN));
        }
        int remaining = controller.remaining(player);
        lore.add(remaining > 0
                ? Stacks.text("Ready in " + Durations.format(remaining), ChatFormatting.RED)
                : Stacks.text("Ready to teleport", ChatFormatting.GREEN));
        return Stacks.of(Items.CLOCK, Stacks.text("Your status", ChatFormatting.WHITE), lore);
    }

    private ItemStack entry(Destination destination) {
        boolean structure = destination.kind() == Destination.Kind.STRUCTURE;
        List<Component> lore = new ArrayList<>();
        lore.add(Stacks.text((structure ? "Structure" : "Biome") + " from " + modName(namespace(destination)),
                ChatFormatting.DARK_GRAY));
        lore.addAll(terms(destination));
        return Stacks.of(Stacks.item(destination),
                Stacks.text(destination.name(), structure ? ChatFormatting.GOLD : ChatFormatting.GREEN), lore);
    }

    private List<Component> terms(Destination destination) {
        Settings settings = controller.settings();
        long price = controller.links().economy() ? settings.price(destination) : 0;
        int playerLevel = controller.links().level(player.getUUID());
        int base = settings.cooldown(destination, 0);
        int cooldown = settings.cooldown(destination, playerLevel);
        String wait = cooldown > 0 ? Durations.format(cooldown) : "none";
        if (cooldown < base) {
            wait += " (level " + playerLevel + ", normally " + Durations.format(base) + ")";
        }
        return List.of(
                Stacks.text("Price: " + (price > 0 ? controller.links().format(price) : "free"), ChatFormatting.YELLOW),
                Stacks.text("Cooldown: " + wait, ChatFormatting.AQUA),
                Stacks.text("Click to teleport", ChatFormatting.GRAY));
    }

    private ItemStack pageInfo(Pages pages, int total) {
        List<Component> lore = new ArrayList<>();
        lore.add(Stacks.text(total + " destinations", ChatFormatting.GRAY));
        if (!listing.query().isEmpty()) {
            lore.add(Stacks.text("Search: " + listing.query(), ChatFormatting.GRAY));
        }
        if (balance != null) {
            lore.add(Stacks.text("Balance: " + balance, ChatFormatting.YELLOW));
        }
        return Stacks.of(Items.PAPER,
                Stacks.text("Page " + (pages.page() + 1) + " of " + pages.count(), ChatFormatting.WHITE), lore);
    }

    private static ItemStack searchIcon() {
        return Stacks.of(Items.SPYGLASS, Stacks.text("Search", ChatFormatting.WHITE),
                List.of(Stacks.text("Find a biome or structure by name", ChatFormatting.GRAY)));
    }

    private static ItemStack closeIcon() {
        return Stacks.of(Items.BARRIER, Stacks.text("Close", ChatFormatting.RED), List.of());
    }

    private static String namespace(Destination destination) {
        return ResourceLocation.parse(destination.id()).getNamespace();
    }

    private static String modName(String namespace) {
        return ModList.get().getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .orElse(namespace);
    }

    private void browse(Destination.Kind kind) {
        show(new Listing("", Catalog.entries(level, kind)));
    }

    private void back() {
        show(null);
    }

    private void show(Listing next) {
        listing = next;
        mod = null;
        page = 0;
        Menus.sound(player, SoundEvents.UI_BUTTON_CLICK.value(), 1.0F);
        render();
    }

    private void turn(int step) {
        page += step;
        Menus.sound(player, SoundEvents.BOOK_PAGE_TURN, 1.0F);
        render();
    }

    private void filter(List<String> mods, int step) {
        mod = Pages.cycle(mods, mod, step);
        page = 0;
        Menus.sound(player, SoundEvents.UI_BUTTON_CLICK.value(), 1.2F);
        render();
    }

    private void start(Destination destination) {
        if (controller.settings().blocked(destination)) {
            Menus.sound(player, SoundEvents.VILLAGER_NO, 1.0F);
            render();
            return;
        }
        guard.seal();
        controller.start(player, destination,
                () -> leave(player::closeContainer),
                () -> {
                    guard = new ClickGuard(player.server.getTickCount());
                    Menus.sound(player, SoundEvents.VILLAGER_NO, 1.0F);
                    render();
                });
    }

    private void search(String query) {
        leave(() -> Menus.search(player, controller, query));
    }

    private void close() {
        leave(player::closeContainer);
    }

    private void leave(Runnable task) {
        guard.seal();
        Menus.sound(player, SoundEvents.UI_BUTTON_CLICK.value(), 1.0F);
        Menus.later(player, this, task);
    }

    private void put(int slot, ItemStack icon) {
        getContainer().setItem(slot, icon);
    }

    private void button(int slot, ItemStack icon, IntConsumer action) {
        put(slot, icon);
        buttons.put(slot, action);
    }

    // Never calls super, so no click can move an item; vanilla then resyncs whatever the client predicted.
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player clicker) {
        // The offhand is not part of this menu, so only an inventory resync undoes a predicted swap.
        if (clickType == ClickType.SWAP && button == Inventory.SLOT_OFFHAND) {
            player.inventoryMenu.sendAllDataToRemote();
        }
        IntConsumer action = buttons.get(slotId);
        if (action != null && clicker == player
                && guard.accept(clickType == ClickType.PICKUP, button, player.server.getTickCount())) {
            action.accept(button);
        }
    }

    @Override
    public void broadcastChanges() {
        if (listing == null && player.server.getTickCount() - renderedAt >= REFRESH_TICKS) {
            render();
        }
        super.broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player clicker, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return false;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return false;
    }

    @Override
    public boolean stillValid(Player viewer) {
        return viewer == player && player.isAlive() && !player.hasDisconnected() && player.serverLevel() == level;
    }
}
