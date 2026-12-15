package com.betterrtp.ui;

import com.betterrtp.config.Settings;
import com.betterrtp.core.ClickGuard;
import com.betterrtp.core.Destination;
import com.betterrtp.mc.Controller;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Text search on a vanilla anvil screen; it never costs experience and never hands out an item. */
final class SearchMenu extends AnvilMenu {
    private final ServerPlayer owner;
    private final Controller controller;
    private final ServerLevel level;
    private final ClickGuard guard;
    private final List<Destination> entries;
    private String text;

    SearchMenu(int containerId, Inventory inventory, Controller controller, String query) {
        super(containerId, inventory);
        this.owner = (ServerPlayer) inventory.player;
        this.controller = controller;
        this.level = owner.serverLevel();
        this.guard = new ClickGuard(owner.server.getTickCount());
        this.entries = Menus.everything(owner);
        this.text = query;
        getSlot(INPUT_SLOT).set(input());
    }

    // Replaces the vanilla rename recipe, which leaves the cost at zero.
    @Override
    public void createResult() {
        int found = matches().size();
        resultSlots.setItem(0, found == 0
                ? Stacks.of(Items.BARRIER, Stacks.text("No matches", ChatFormatting.RED), List.of())
                : Stacks.of(Items.PAPER,
                        Stacks.text(found + (found == 1 ? " match" : " matches"), ChatFormatting.GREEN),
                        List.of(Stacks.text("Click to view", ChatFormatting.GRAY))));
    }

    @Override
    public boolean setItemName(String name) {
        String filtered = StringUtil.filterText(name);
        if (filtered.length() > MAX_NAME_LENGTH) {
            return false;
        }
        boolean changed = !filtered.equals(text);
        text = filtered;
        createResult();
        // The client predicts its own result and cost, so both are resent even when unchanged here.
        owner.connection.send(new ClientboundContainerSetSlotPacket(
                containerId, incrementStateId(), RESULT_SLOT, getSlot(RESULT_SLOT).getItem().copy()));
        owner.connection.send(new ClientboundContainerSetDataPacket(containerId, 0, 0));
        return changed;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player clicker) {
        if (clickType == ClickType.SWAP && button == Inventory.SLOT_OFFHAND) {
            owner.inventoryMenu.sendAllDataToRemote();
        }
        // Resending the input with the typed name keeps the client's text box from resetting.
        getSlot(INPUT_SLOT).set(input());
        // A click predicted against a stale cost may have taken levels on the client only.
        owner.setExperienceLevels(owner.experienceLevel);
        sendAllDataToRemote();
        if (slotId != RESULT_SLOT || clicker != owner
                || !guard.accept(clickType == ClickType.PICKUP, button, owner.server.getTickCount())) {
            return;
        }
        List<Destination> found = matches();
        if (found.isEmpty()) {
            Menus.sound(owner, SoundEvents.VILLAGER_NO, 1.0F);
            return;
        }
        guard.seal();
        Menus.sound(owner, SoundEvents.UI_BUTTON_CLICK.value(), 1.0F);
        Listing results = new Listing(text.strip(), found);
        Menus.later(owner, this, () -> Menus.hub(owner, controller, results));
    }

    private List<Destination> matches() {
        Settings settings = controller.settings();
        String query = text.strip();
        return entries.stream()
                .filter(destination -> !settings.blocked(destination))
                .filter(destination -> destination.matches(query))
                .toList();
    }

    private ItemStack input() {
        return Stacks.of(Items.NAME_TAG, Component.literal(text),
                List.of(Stacks.text("Type a name above", ChatFormatting.GRAY)));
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
        return viewer == owner && owner.isAlive() && !owner.hasDisconnected() && owner.serverLevel() == level;
    }
}
