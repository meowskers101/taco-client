package dev.donut.client.config;

/** Builder preferences only; building always requires an explicit Start action. */
public final class AutoBuilderSettings {
    public boolean favorite = false;
    public double previewOpacity = .28;
    public boolean spectreCreative = true;
    /** Keep building cells that have no block underneath or beside them. */
    public boolean placeInAir = true;
    /** Climb towards out-of-reach cells on temporary blocks, then remove them. */
    public boolean scaffoldTower = true;
    /** Take only the materials the build is short of from containers around the build. */
    public boolean withdrawFromStorage = true;
    /** Silence game audio while the builder runs, then restore the previous master volume. */
    public boolean muteWhileBuilding = true;
    /** Let Baritone do the walking when its mod is installed. */
    public boolean useBaritone = true;
    /** Hand the whole schematic to Baritone's builder; Taco Client only adds temporary blocks. */
    public boolean baritoneBuilds = true;
    /** Buy missing materials from an auction house instead of stopping the build. */
    public boolean donutSmpMode = false;
    /** Highest price per purchase the auction mode will pay. */
    public int auctionMaxPrice = 100000;
    /** Auction search command; %s is replaced with the item name. */
    public String auctionCommand = "ah search %s";
    /** Place a buy order just above the top existing order instead of buying a listing. */
    public boolean donutSmpOrders = true;
    /** Create-order command; %s item name, %q quantity, %p price. */
    public String auctionOrderCommand = "ah order %s %q %p";
    /** Percent above the top existing order that a new order pays. */
    public int auctionOrderMarkup = 5;
    /** How many items one order asks for. */
    public int auctionOrderQuantity = 16;

    public void sanitize() {
        previewOpacity = Double.isFinite(previewOpacity) ? Math.clamp(previewOpacity, .08, .8) : .28;
        auctionMaxPrice = Math.max(1, auctionMaxPrice);
        auctionOrderMarkup = Math.clamp(auctionOrderMarkup, 0, 100);
        auctionOrderQuantity = Math.clamp(auctionOrderQuantity, 1, 3456);
    }
}
