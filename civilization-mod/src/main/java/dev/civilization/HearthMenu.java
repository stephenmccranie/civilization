package dev.civilization;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The menu at a hearth, in the cabinet interface and with no Coal slots. Everyone there sees its header: state, tier,
 * reserve, burn and hours left. The owner alone gets the whitelist, the open-to-sale switch, Take Coal and Collect; the
 * whitelist Take Coal; anyone else Buy while the claim is open to sale. Each action is resolved on the server as it is
 * pressed.
 */
public final class HearthMenu extends AbstractContainerMenu {
    /** What the player may do and see, in {@link HearthPayload.State#flags}. */
    public static final int OWNER = 1, TAKE = 2, COLLECT = 4, FOR_SALE = 8, BUY = 16, CONFIRM = 32, BURNING = 64;
    public static final int TAKE_BUTTON = 0, COLLECT_BUTTON = 1, SALE_BUTTON = 2, BUY_BUTTON = 3;
    private final ServerPlayer player;
    private final HearthBlockEntity hearth;
    private final CivicData data;
    private final CivicData.Claim claim;
    private HearthPayload.State sent;
    private long confirmUntil;
    private int confirmPrice;
    private String notice = "";
    public HearthPayload.State state = new HearthPayload.State(0, List.of("Loading…"), List.of(), 0, 0, "");

    public static void open(ServerPlayer player, HearthBlockEntity hearth) {
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new HearthMenu(id, inventory, player, hearth), Component.translatable("block.civilization.hearth")));
    }
    public HearthMenu(int id, Inventory inventory) { this(id, inventory, null, null); }
    private HearthMenu(int id, Inventory inventory, ServerPlayer player, HearthBlockEntity hearth) {
        super(CivicContent.HEARTH_MENU.get(), id);
        this.player = player; this.hearth = hearth;
        data = player == null ? null : CivicData.get(player.server);
        claim = player == null ? null : CivicService.claim(data, CivicService.address(player.serverLevel(), hearth.getBlockPos()));
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18, 85 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, 143));
    }
    @Override public boolean stillValid(Player p) { return player == null || p == player && hearth.stillValid(p) && data.claims.get(claim.at) == claim; }
    @Override public ItemStack quickMoveStack(Player p, int index) { return ItemStack.EMPTY; }
    @Override public boolean clickMenuButton(Player p, int button) {
        if (player == null || p != player || !stillValid(p)) return false;
        long now = System.currentTimeMillis();
        notice = switch (button) {
            case TAKE_BUTTON -> CivicService.take(data, claim, player, now);
            case COLLECT_BUTTON -> "Collected " + data.collect(claim.at, player) + " Coal.";
            case SALE_BUTTON -> CivicService.sale(data, claim, player, now);
            case BUY_BUTTON -> buy(now);
            default -> notice;
        };
        broadcastChanges(); return true;
    }
    /** The first press names the price; a second within ten seconds pays it, if it still stands. */
    private String buy(long now) {
        if (confirmUntil > now) { confirmUntil = 0; return CivicService.buy(data, claim, player, now, confirmPrice); }
        data.settle(claim, now);
        if ((flags(now) & BUY) == 0) return "This claim is not open to sale.";
        confirmPrice = claim.price(); confirmUntil = now + 10_000;
        return "Buy for " + confirmPrice + " Coal? Press again to pay. The owner then has 48 hours to move out.";
    }
    public void whitelist(String name, boolean remove) {
        if (player == null || !stillValid(player)) return;
        data.settle(claim, System.currentTimeMillis());
        if (!data.owns(claim.owner, player.getUUID())) return;
        if (!name.matches("[A-Za-z0-9_]{1,16}")) { notice = "Enter a Minecraft username."; broadcastChanges(); return; }
        for (var online : player.server.getPlayerList().getPlayers()) data.knownPlayers.put(online.getUUID(), online.getGameProfile().getName());
        var id = data.knownPlayers.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name)).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        if (remove && id == null) id = claim.whitelist.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name)).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        if (id == null) notice = "That player must join this server first.";
        else if (id.equals(claim.owner.id())) notice = "The owner already has access.";
        else if (remove) { claim.whitelist.remove(id); notice = "Removed " + name + "."; }
        else if (claim.whitelist.size() >= 128 && !claim.whitelist.containsKey(id)) notice = "This claim's whitelist is full.";
        else { claim.whitelist.put(id, data.knownPlayers.get(id)); notice = "Added " + name + "."; }
        data.setDirty(); broadcastChanges();
    }
    private int flags(long now) {
        var id = player.getUUID(); boolean owner = data.owns(claim.owner, id), burning = claim.tier > 0 && claim.energy > 0;
        int flags = owner ? OWNER : 0;
        if (data.canUse(claim, id) && claim.buyer == null) flags |= TAKE;
        if (data.availableCoal(claim.at, id) > 0) flags |= COLLECT;
        if (claim.forSale) flags |= FOR_SALE;
        if (burning) flags |= BURNING;
        if (burning && claim.forSale && claim.buyer == null && !owner) flags |= BUY;
        if (confirmUntil > now) flags |= CONFIRM;
        return flags;
    }
    private static String span(long millis) {
        long minutes = Math.max(0, millis) / 60_000;
        return minutes >= 60 ? minutes / 60 + " h" : minutes + " min";
    }
    private List<String> header(long now) {
        var lines = new ArrayList<String>();
        long kindling = claim.protectsFrom - now;
        lines.add(claim.tier == 0 ? "Unbuilt · finish its first stage"
                : claim.energy == 0 ? "Cold · feed it Coal to claim the land"
                : claim.buyer != null ? "Sold · handover in " + span(claim.handoverAt - now + 59_999)
                : kindling > 0 ? (claim.settledRadius > 0 ? "Rising · new ground protects in " : "Kindling · protects in ") + span(kindling + 59_999)
                : "Burning");
        int width = CivicData.Claim.WIDTH[claim.tier];
        lines.add((claim.tier == 0 ? "No ground" : "Tier " + CivicService.numeral(claim.tier) + " · " + width + " × " + width + " × " + CivicData.Claim.HEIGHT) + " · " + data.ownerName(claim.owner, player.server));
        lines.add(claim.coal() + " Coal" + (claim.tier == 0 ? "" : " · " + claim.rate() + " Coal/h · " + span(claim.energy / claim.rate()) + " left"));
        if (!hearth.waiting().isEmpty()) lines.add(hearth.waiting());
        else if (claim.forSale && claim.buyer == null) lines.add("Open to sale for " + claim.price() + " Coal");
        return List.copyOf(lines);
    }
    @Override public void broadcastChanges() {
        if (player != null) {
            long now = System.currentTimeMillis(); data.settle(claim, now);
            int flags = flags(now);
            var names = new ArrayList<String>();
            if ((flags & OWNER) != 0) claim.whitelist.forEach((id, recorded) -> names.add(data.knownPlayers.getOrDefault(id, recorded)));
            names.sort(String.CASE_INSENSITIVE_ORDER);
            state = new HearthPayload.State(containerId, header(now), List.copyOf(names), flags, claim.coal(), notice);
            if (!state.equals(sent) && player.containerMenu == this) { net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, state); sent = state; }
        }
        super.broadcastChanges();
    }
}
