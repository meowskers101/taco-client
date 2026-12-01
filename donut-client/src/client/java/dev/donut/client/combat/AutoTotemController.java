package dev.donut.client.combat;

import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.config.AutoTotemSettings;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.freecam.FreecamController;
import dev.donut.client.spectrebuilder.BuilderPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;

/**
 * Keeps a Totem of Undying in the offhand, ported from Taco Client 4.0. The inventory mode swaps
 * through the always-open inventory menu without opening a screen; the hotbar mode selects the
 * totem, sends the vanilla offhand swap and returns to the previous slot.
 */
public final class AutoTotemController {
    private static final int OFFHAND_BUTTON = 40;

    private final ClientConfig config;
    private LocalPlayer player;
    private long tick;
    private long nextAction;
    private int restoreSlot = -1;
    private long restoreAt;

    public AutoTotemController(ClientConfig config) { this.config = config; }

    public void tick(Minecraft client) {
        AutoTotemSettings settings = config.autoTotem;
        if (client.player != player) {
            player = client.player;
            tick = 0;
            nextAction = 0;
            restoreSlot = -1;
            restoreAt = 0;
        }
        if (!settings.enabled || player == null) {
            restoreSlot = -1;
            return;
        }
        if (client.level == null || client.gameMode == null || client.getConnection() == null
                || client.screen != null || client.isPaused()) return;
        if (player.isRemoved() || !player.isAlive() || player.isPassenger()) return;
        if (FreecamController.enabled() || AutoBuilderController.get().isRunning() || BuilderPlacement.placing()) return;
        tick++;
        if (restoreSlot >= 0 && tick >= restoreAt) {
            Inventory inventory = player.getInventory();
            if (inventory.getSelectedSlot() != restoreSlot) inventory.setSelectedSlot(restoreSlot);
            restoreSlot = -1;
        }
        if (tick < nextAction) return;
        if (hasTotem(player)) return;
        Inventory inventory = player.getInventory();
        if (settings.mode == AutoTotemSettings.Mode.HOTBAR) {
            int slot = hotbarTotem(inventory);
            if (slot < 0) return;
            if (restoreSlot < 0) restoreSlot = inventory.getSelectedSlot();
            restoreAt = tick + Math.max(0, settings.switchBackDelay);
            inventory.setSelectedSlot(slot);
            sendOffhandSwap(client);
            nextAction = tick + Math.max(1, settings.swapDelay);
            return;
        }
        int source = totemSource(inventory);
        if (source < 0) return;
        int menuSlot = source < 9 ? 36 + source : source;
        client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, menuSlot, OFFHAND_BUTTON,
                ClickType.SWAP, player);
        nextAction = tick + Math.max(settings.retryDelay, settings.swapDelay);
    }

    public void disconnect() {
        player = null;
        tick = 0;
        nextAction = 0;
        restoreSlot = -1;
        restoreAt = 0;
    }

    private static boolean hasTotem(LocalPlayer player) {
        return player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
    }

    private static int hotbarTotem(Inventory inventory) {
        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getItem(slot).is(Items.TOTEM_OF_UNDYING)) return slot;
        }
        return -1;
    }

    private static int totemSource(Inventory inventory) {
        for (int slot = 9; slot < 36; slot++) {
            if (inventory.getItem(slot).is(Items.TOTEM_OF_UNDYING)) return slot;
        }
        return hotbarTotem(inventory);
    }

    private static void sendOffhandSwap(Minecraft client) {
        ClientPacketListener connection = client.getConnection();
        if (connection == null) return;
        connection.send(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
    }
}
