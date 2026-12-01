package dev.donut.client.autobuild;

import dev.donut.client.config.AutoBuilderSettings;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Buys a missing build material from an auction house (DonutSMP and servers with the same layout):
 * it runs the search command, then either buys the cheapest listing whose lore price is within the
 * cap, or places a buy order just above the top existing order and waits for it to fill.
 * The commands live in settings because servers spell the auction differently.
 */
public final class AuctionHouse {
    public enum State { IDLE, SEARCHING, BUYING, ORDERING, FAILED }

    private static final Pattern NUMBER = Pattern.compile("([0-9][0-9,.]*)");
    /** Ticks to wait for the market GUI, for a bought item, and for a buy order to fill. */
    private static final int SEARCH_TIMEOUT = 120, PURCHASE_TIMEOUT = 40, ORDER_TIMEOUT = 1200;
    private static State state = State.IDLE;
    private static Item wanted;
    /** A material whose search or purchase came back empty; it is not retried until the next Resume. */
    private static Item failed;
    private static int cap, waited, quantity, markup;
    private static long paid;
    private static boolean orders;
    private static String orderCommand = "";
    private static String message = "";
    /** A container the server opened in answer to our search, not a menu the player opened themselves. */
    private static boolean searchScreen;

    private AuctionHouse() { }

    /** Starts a search; returns false when a purchase is not possible and the caller should report it. */
    public static boolean request(Minecraft client, Item item, int needed, AutoBuilderSettings settings) {
        if (busy()) return true;
        if (client.player == null) return false;
        // One empty market is not retried forever: the caller pauses and the player decides.
        if (failed == item) return false;
        String term = searchTerm(item);
        if (term.isBlank()) {
            failed = item;
            state = State.FAILED;
            message = "Auction: " + item.getName().getString() + " has no search name";
            return false;
        }
        wanted = item;
        cap = Math.max(1, settings.auctionMaxPrice);
        orders = settings.donutSmpOrders;
        orderCommand = settings.auctionOrderCommand;
        markup = Math.max(0, settings.auctionOrderMarkup);
        quantity = Math.max(Math.max(1, needed), settings.auctionOrderQuantity);
        waited = 0;
        paid = -1;
        searchScreen = false;
        state = State.SEARCHING;
        message = "Auction: searching for " + term;
        String template = settings.auctionCommand == null || settings.auctionCommand.isBlank()
                ? "ah search %s" : settings.auctionCommand;
        client.player.connection.sendCommand(template.replace("%s", term));
        return true;
    }

    public static void tick(Minecraft client) {
        if (!busy() || client.player == null || client.gameMode == null) return;
        waited++;
        if (state == State.ORDERING) {
            // A buy order fills whenever a seller accepts it, so wait for the item instead of a GUI click.
            if (has(client, wanted)) {
                state = State.IDLE;
                message = "Auction: order filled for " + name();
            } else if (waited > ORDER_TIMEOUT) {
                fail(client, "Auction: the order for " + quantity + " " + name() + " at " + paid + " is still unfilled");
            }
            return;
        }
        if (state == State.BUYING) {
            if (waited <= PURCHASE_TIMEOUT) return;
            close(client);
            if (has(client, wanted)) {
                state = State.IDLE;
                message = "Auction: received " + name() + (paid < 0 ? "" : " for " + paid);
            } else {
                fail(client, "Auction: the purchase of " + name() + " did not arrive");
            }
            return;
        }
        if (waited > SEARCH_TIMEOUT) {
            fail(client, "Auction: no " + name() + " listing arrived in time");
            return;
        }
        if (!(client.screen instanceof AbstractContainerScreen<?> screen)) return;
        // The player's own inventory is never the market: buying from it would move their items.
        if (screen.getMenu() == client.player.inventoryMenu) return;
        searchScreen = true;
        var menu = screen.getMenu();
        if (orders) {
            placeOrder(client, menu);
            return;
        }
        int bestSlot = -1;
        long bestPrice = Long.MAX_VALUE;
        for (var slot : menu.slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !stack.is(wanted)) continue;
            long price = price(stack);
            if (price < 0 || price > cap || price >= bestPrice) continue;
            bestPrice = price;
            bestSlot = slot.index;
        }
        if (bestSlot < 0) {
            fail(client, "Auction: nothing under " + cap + " for " + name());
            return;
        }
        client.gameMode.handleInventoryMouseClick(menu.containerId, bestSlot, 0, ClickType.QUICK_MOVE, client.player);
        state = State.BUYING;
        waited = 0;
        paid = bestPrice;
        message = "Auction: buying " + name() + " for " + bestPrice;
    }

    /** Outbids the highest order on screen by the configured markup, then waits for a seller. */
    private static void placeOrder(Minecraft client, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        long top = -1;
        for (var slot : menu.slots) {
            ItemStack stack = slot.getItem();
            if (stack.isEmpty() || !stack.is(wanted)) continue;
            // Existing orders are what a new order has to beat, so the highest price wins, not the lowest.
            long price = price(stack);
            if (price > top) top = price;
        }
        if (top < 0) {
            fail(client, "Auction: no order price visible for " + name() + " - set auctionCommand to the orders view");
            return;
        }
        long bid = top + Math.max(1, Math.round(top * (markup / 100.0)));
        if (bid > cap) bid = cap;
        if (bid <= top) {
            fail(client, "Auction: the top order for " + name() + " is " + top + ", at the " + cap + " cap");
            return;
        }
        close(client);
        String template = orderCommand == null || orderCommand.isBlank() ? "ah order %s %q %p" : orderCommand;
        String command = template.replace("%s", searchTerm(wanted))
                .replace("%q", Integer.toString(quantity))
                .replace("%p", Long.toString(bid));
        client.player.connection.sendCommand(command);
        state = State.ORDERING;
        waited = 0;
        paid = bid;
        message = "Auction: ordered " + quantity + " " + name() + " at " + bid;
    }

    public static boolean busy() { return state == State.SEARCHING || state == State.BUYING || state == State.ORDERING; }

    public static String status() { return message; }

    public static void cancel() {
        state = State.IDLE;
        wanted = null;
        failed = null;
        waited = 0;
        paid = -1;
        quantity = 0;
        searchScreen = false;
        message = "";
    }

    /** Ends the search with a message; the caller pauses so the player can fix the cause. */
    private static void fail(Minecraft client, String text) {
        state = State.FAILED;
        message = text;
        failed = wanted;
        close(client);
    }

    /** Closes only the search container we caused, never a menu the player opened. */
    private static void close(Minecraft client) {
        if (!searchScreen) return;
        searchScreen = false;
        if (client.player != null && client.player.containerMenu != client.player.inventoryMenu)
            client.player.closeContainer();
    }

    /** Slots the builder places from: the inventory item it is short of, at all. */
    private static boolean has(Minecraft client, Item item) {
        if (item == null || client.player == null) return false;
        var inventory = client.player.getInventory();
        for (int slot = 0; slot < 36; slot++)
            if (inventory.getItem(slot).is(item)) return true;
        return false;
    }

    private static String name() {
        return wanted == null ? "material" : wanted.getName().getString();
    }

    /** Item ids are namespaced paths: block.minecraft.oak_slab becomes oak_slab for the search. */
    private static String searchTerm(Item item) {
        String id = item.getDescriptionId();
        int dot = id.indexOf('.');
        return (dot < 0 ? id : id.substring(dot + 1).replace('.', '_')).trim();
    }

    /** The smallest number in the lore, which is where auction plugins put a price or an order. */
    private static long price(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        long cheapest = -1;
        for (var line : lore.lines()) {
            var matcher = NUMBER.matcher(line.getString());
            while (matcher.find()) {
                try {
                    long value = Long.parseLong(matcher.group(1).replace(",", "").replace(".", ""));
                    if (cheapest < 0 || value < cheapest) cheapest = value;
                } catch (NumberFormatException ignored) {
                    // A number too large to be a price is not a price.
                }
            }
        }
        return cheapest;
    }
}
