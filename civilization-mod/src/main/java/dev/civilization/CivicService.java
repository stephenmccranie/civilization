package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class CivicService {
    /** The most Coal a hearth's bays hold. */
    public static final int MAX_RESERVE = 864, WARM_UP_HOURS = 24;
    public static CivicData.Address address(ServerLevel level, BlockPos pos) { return new CivicData.Address(level.dimension().location().toString(), pos); }
    public static CivicData.Owner personal(ServerPlayer player) { return new CivicData.Owner(player.getUUID(), false); }
    /** The hearth's claim, made cold and unowned the first time the hearth asks for it. */
    public static CivicData.Claim claim(CivicData d, CivicData.Address at) {
        return d.claims.computeIfAbsent(at, ignored -> { var c = new CivicData.Claim(); c.at = at; c.lastUpdate = System.currentTimeMillis(); d.setDirty(); return c; });
    }
    /** Feeds what the reserve has room for of the held Coal; lighting a cold hearth claims its ground for the player. */
    public static String feed(CivicData d, CivicData.Claim c, ServerPlayer player, ItemStack held, long now) {
        d.settle(c, now);
        if (c.tier == 0) return "Finish the hearth's first stage before lighting it.";
        boolean lighting = c.energy == 0;
        if (!lighting && !d.canUse(c, player.getUUID()) && !d.owns(c.buyer, player.getUUID())) return "Only the owner and whitelist feed this hearth.";
        if (lighting && d.conflicts(c, now)) return "This hearth's ground overlaps a burning neighbour's claim.";
        int amount = Math.min(held.getCount(), (int)((MAX_RESERVE * CivicData.Claim.COAL - c.energy) / CivicData.Claim.COAL));
        if (amount <= 0) return "The coal bays are full.";
        held.shrink(amount); player.getInventory().setChanged();
        if (lighting) c.acquire(personal(player), now);
        c.energy += amount * CivicData.Claim.COAL; d.setDirty();
        return lighting ? "Lit with " + amount + " Coal. The claim protects in 10 minutes." : "Fed " + amount + " Coal. Reserve: " + c.coal() + " Coal.";
    }
    /** A stack of whole Coal out of the reserve, for the owner and whitelist outside a sale. */
    public static String take(CivicData d, CivicData.Claim c, ServerPlayer player, long now) {
        d.settle(c, now);
        if (!d.canUse(c, player.getUUID())) return "Only the owner and whitelist take Coal.";
        if (c.buyer != null) return "The reserve is locked until the sale completes.";
        var coal = KilnContent.MINERAL_COAL.toStack(); int count = Math.min(coal.getMaxStackSize(), c.coal());
        if (count == 0) return "No whole Coal in the reserve.";
        if (!CivicItems.exchange(player, ItemStack.EMPTY, 0, coal, count)) return "Make room for the Coal.";
        c.energy -= count * CivicData.Claim.COAL; d.setDirty(); return "Took " + count + " Coal.";
    }
    /**
     * Makes the claim follow its hearth's whole stages: it steps down at once, and rises once it can warm the new stage.
     * With Coal in the reserve the warm-up is 24 hours of the new upkeep, and a rise that would empty the reserve or reach
     * over a burning neighbour's ground waits. A cold hearth rises freely; lighting it checks its ground. The tier holds
     * while a sale runs. Returns why a built stage does not burn yet, or "".
     */
    public static String follow(CivicData d, CivicData.Claim c, int stages, long now) {
        d.settle(c, now);
        if (c.buyer != null || stages == c.tier) return "";
        int old = c.tier;
        if (stages > old && c.energy > 0) {
            long cost = WARM_UP_HOURS * CivicData.Claim.UPKEEP[stages] * CivicData.Claim.COAL;
            if (c.energy <= cost) return "Stage " + numeral(stages) + " waits: its warm-up needs over " + cost / CivicData.Claim.COAL + " Coal";
            c.tier = stages;
            if (d.conflicts(c, now)) { c.tier = old; return "Stage " + numeral(stages) + " waits: its ground overlaps a burning claim"; }
            c.energy -= cost;
        }
        c.tier = stages; c.resized(old, now); d.rebuildIndex(); d.setDirty();
        return "";
    }
    public static String numeral(int tier) { return new String[]{"0", "I", "II", "III"}[tier]; }
    /** The owner opens the claim to sale, or closes it, at any time outside a sale. */
    public static String sale(CivicData d, CivicData.Claim c, ServerPlayer player, long now) {
        d.settle(c, now);
        if (!d.owns(c.owner, player.getUUID())) return "Only the owner sells this claim.";
        if (c.buyer != null) return "The claim is already sold.";
        c.forSale = !c.forSale; d.setDirty();
        return c.forSale ? "Open to sale: anyone may buy for " + c.price() + " Coal." : "Closed to sale.";
    }
    /** Buys an open claim at the price it shows, drawn whole from what the player carries and the stores within reach. */
    public static String buy(CivicData d, CivicData.Claim c, ServerPlayer player, long now, int expectedPrice) {
        d.settle(c, now);
        if (c.tier == 0 || c.energy == 0) return "This hearth is cold. Feed it Coal to claim the land.";
        if (d.owns(c.owner, player.getUUID())) return "You own this claim.";
        if (c.buyer != null) return "This claim is already sold.";
        if (!c.forSale) return "This claim is not open to sale.";
        int price = c.price();
        if (price != expectedPrice) return "The price is now " + price + " Coal. Review the offer again.";
        var coal = KilnContent.MINERAL_COAL.toStack();
        int held = CraftingSources.count(player, coal);
        if (held < price) return "Bring " + price + " Coal: you carry and can reach " + held + ".";
        CraftingSources.pay(player, coal, price);
        c.buyer = personal(player); c.escrow = price; c.handoverAt = now + CivicData.Claim.MOVE_MILLIS; d.setDirty();
        for (var online : player.server.getPlayerList().getPlayers()) if (d.owns(c.owner, online.getUUID()))
            online.sendSystemMessage(net.minecraft.network.chat.Component.literal("Your claim at " + c.at.pos().toShortString()
                    + " is sold. You have 48 hours to move out; the reserve is locked and the hearth must stay fed for the sale to complete."));
        return "Bought for " + price + " Coal. The owner has 48 hours to move out; keep the hearth fed until the handover.";
    }
    /** A broken hearth drops its whole Coal and gives up its ground, except during a sale, which keeps the claim. */
    public static void removed(ServerLevel level, BlockPos pos) {
        var d = CivicData.get(level.getServer()); var at = address(level, pos);
        var c = d.claims.get(at); if (c == null) return; d.settle(c, System.currentTimeMillis());
        if (c.buyer != null) return;
        drop(level, pos, KilnContent.MINERAL_COAL.toStack(), c.coal());
        d.claims.remove(at); d.rebuildIndex(); d.setDirty();
    }
    public static void placedShop(ServerLevel level, BlockPos pos, ServerPlayer player) {
        var d = CivicData.get(level.getServer()); var at = address(level, pos);
        if (!d.shops.containsKey(at)) { var s = new CivicData.Shop(); s.at = at; s.owner = personal(player); d.shops.put(at, s); d.setDirty(); }
    }
    public static String trade(CivicData d, CivicData.Shop shop, ServerPlayer player) {
        if (shop.template.isEmpty() || shop.payment.isEmpty()) return "Select both exchange items first.";
        var storage = new java.util.ArrayList<ItemStack>(); shop.inventory.forEach(s -> storage.add(s.copy()));
        // Debit the counter first: incoming items cannot fund this same exchange.
        if (!CivicItems.exchange(storage, shop.payment, shop.price, shop.template, shop.amount)) return "Counter needs payment stock or room for incoming goods.";
        if (!CivicItems.exchange(player, shop.template, shop.amount, shop.payment, shop.price)) return "Bring the requested items and make room for payment.";
        for (int i = 0; i < 27; i++) shop.inventory.set(i, storage.get(i));
        d.setDirty(); return "Trade complete.";
    }
    public static void removedShop(ServerLevel level, BlockPos pos) {
        var d = CivicData.get(level.getServer()); var s = d.shops.remove(address(level, pos));
        if (s != null) { for (var item : s.inventory) drop(level, pos, item, item.getCount()); d.setDirty(); }
    }
    private static void drop(ServerLevel level, BlockPos pos, ItemStack template, int count) {
        if (template.isEmpty()) return;
        while (count > 0) { int n = Math.min(count, template.getMaxStackSize()); net.minecraft.world.level.block.Block.popResource(level, pos, template.copyWithCount(n)); count -= n; }
    }
}
