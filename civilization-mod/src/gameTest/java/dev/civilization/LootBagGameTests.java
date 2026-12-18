package dev.civilization;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public final class LootBagGameTests {
    private static final long HOUR = 3600000L;

    /** A real player with only its transport mocked, past spawn protection. */
    static ServerPlayer player(ServerLevel level, String name, Vec3 at) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        p.connection = new FakePlayer(level, profile).connection; p.setGameMode(GameType.SURVIVAL);
        for (int i = 0; i < 61; i++) p.tick();
        p.setPos(at); return p;
    }
    private static ServerPlayer player(GameTestHelper h, String name) { return player(h.getLevel(), name, h.absolutePos(new BlockPos(0, 1, 0)).getCenter()); }
    static void die(ServerPlayer player) { player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE); }
    private static java.util.List<LootBagEntity> bags(GameTestHelper h, ServerPlayer near) {
        return h.getLevel().getEntitiesOfClass(LootBagEntity.class, near.getBoundingBox().inflate(3));
    }
    private static LootBagEntity onlyBag(GameTestHelper h, ServerPlayer near) {
        var found = bags(h, near);
        h.assertTrue(found.size() == 1, "A death with goods leaves exactly one bag, found " + found.size());
        return found.getFirst();
    }
    private static int slotOf(LootBagEntity bag, Item item) {
        for (int i = 0; i < LootBagEntity.SLOTS; i++) if (bag.contents().getItem(i).is(item)) return i;
        throw new IllegalStateException("Bag holds no " + item);
    }

    @GameTest(template = "empty") public static void deathLeavesOneBagThatOnlyGives(GameTestHelper h) {
        var victim = player(h, "victim"); var looter = player(h, "looter");
        victim.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD)); victim.getInventory().setItem(1, new ItemStack(Items.IRON_INGOT, 5));
        victim.getInventory().setItem(2, new ItemStack(Items.BREAD, 3)); victim.getInventory().armor.set(3, new ItemStack(Items.IRON_HELMET));
        victim.getData(Accessories.INVENTORY).setStackInSlot(0, FrontierContent.GEIGER_COUNTER.toStack());
        victim.giveExperienceLevels(30);
        die(victim);
        var bag = onlyBag(h, victim); var held = bag.contents(); var around = victim.getBoundingBox().inflate(3);
        try {
            h.assertTrue(held.countItem(Items.DIAMOND_SWORD) == 1 && held.countItem(Items.IRON_INGOT) == 5 && held.countItem(Items.BREAD) == 3
                    && held.countItem(Items.IRON_HELMET) == 1 && held.countItem(FrontierContent.GEIGER_COUNTER.get()) == 1, "The bag holds everything carried and worn");
            h.assertTrue(victim.getInventory().isEmpty() && victim.getData(Accessories.INVENTORY).getStackInSlot(0).isEmpty()
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class, around).isEmpty() && h.getLevel().getEntitiesOfClass(ExperienceOrb.class, around).isEmpty(),
                    "Nothing stays with the player or scatters on the ground");
            long now = System.currentTimeMillis();
            h.assertTrue(bag.tier() == LootBagRules.STRONGBOX && bag.deadline() > now + 6 * 24 * HOUR && bag.deadline() <= now + 7 * 24 * HOUR, "A diamond sword makes a strongbox that lasts a week");
            h.assertTrue(bag.experience() == 1047 && bag.opens(looter), "The bag holds three quarters of the experience, and a frontier bag opens for anyone");

            h.assertTrue(bag.interact(looter, InteractionHand.MAIN_HAND) == InteractionResult.CONSUME && looter.totalExperience == 1047 && bag.experience() == 0
                    && looter.containerMenu instanceof LootBagMenu, "The first to open the bag receives its experience and sees its goods");
            var menu = looter.containerMenu;
            menu.setCarried(new ItemStack(Items.DIRT)); menu.clicked(53, 0, ClickType.PICKUP, looter);
            looter.getInventory().setItem(0, new ItemStack(Items.DIRT)); menu.clicked(LootBagEntity.SLOTS + 27, 0, ClickType.QUICK_MOVE, looter);
            h.assertTrue(held.countItem(Items.DIRT) == 0 && menu.getCarried().is(Items.DIRT) && looter.getInventory().getItem(0).is(Items.DIRT), "Nothing can be put into a bag");
            menu.setCarried(ItemStack.EMPTY); looter.getInventory().setItem(0, ItemStack.EMPTY);

            menu.clicked(slotOf(bag, Items.DIAMOND_SWORD), 0, ClickType.QUICK_MOVE, looter);
            h.assertTrue(looter.getInventory().countItem(Items.DIAMOND_SWORD) == 1 && bag.tier() == LootBagRules.SATCHEL
                    && bag.deadline() <= System.currentTimeMillis() + 24 * HOUR, "Taking the diamond leaves a satchel with at most a day");
            menu.clicked(slotOf(bag, Items.IRON_INGOT), 0, ClickType.QUICK_MOVE, looter); menu.clicked(slotOf(bag, Items.IRON_HELMET), 0, ClickType.QUICK_MOVE, looter);
            h.assertTrue(bag.tier() == LootBagRules.SACK && bag.deadline() <= System.currentTimeMillis() + HOUR && bag.isAlive(), "Taking the iron leaves a sack with at most an hour");
            menu.clicked(slotOf(bag, Items.BREAD), 0, ClickType.QUICK_MOVE, looter); menu.clicked(slotOf(bag, FrontierContent.GEIGER_COUNTER.get()), 0, ClickType.QUICK_MOVE, looter);
            h.assertTrue(bag.isRemoved() && looter.getInventory().countItem(Items.BREAD) == 3 && looter.getInventory().countItem(Items.IRON_INGOT) == 5, "An emptied bag vanishes, and its goods exist once");
        } finally { bag.discard(); }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "claim-aBagInAClaimOpensOnlyForItsOwner") public static void aBagInAClaimOpensOnlyForItsOwner(GameTestHelper h) {
        var d = CivicData.get(h.getLevel().getServer()); var at = h.absolutePos(new BlockPos(0, 1, 0));
        var c = new CivicData.Claim(); c.at = new CivicData.Address("minecraft:overworld", at); c.owner = new CivicData.Owner(UUID.randomUUID(), false);
        c.tier = 1; c.energy = 200 * CivicData.Claim.COAL; c.lastUpdate = System.currentTimeMillis();
        d.claims.put(c.at, c); d.rebuildIndex();
        try {
            var visitor = player(h, "visitor"); var stranger = player(h, "stranger");
            visitor.getInventory().setItem(0, new ItemStack(Items.BREAD)); die(visitor);
            var bag = onlyBag(h, visitor);
            h.assertTrue(bag.opens(visitor) && !bag.opens(stranger) && bag.interact(stranger, InteractionHand.MAIN_HAND) == InteractionResult.FAIL
                    && stranger.containerMenu == stranger.inventoryMenu, "A bag left in a safe zone opens only for the player who died");
            var reach = new PlayerInteractEvent.EntityInteract(visitor, InteractionHand.MAIN_HAND, bag); NeoForge.EVENT_BUS.post(reach);
            h.assertTrue(!reach.isCanceled(), "The claim does not lock a visitor out of their own bag");
            bag.discard();
            var outlaw = player(h, "outlaw"); outlaw.getInventory().setItem(0, new ItemStack(Items.BREAD));
            SafeZone.mark(outlaw, System.currentTimeMillis()); die(outlaw);
            var open = onlyBag(h, outlaw);
            h.assertTrue(open.opens(stranger), "A marked player's bag is open to anyone, even in a claim");
            open.discard();
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }

    @GameTest(template = "empty") public static void aBagEndsOnlyWhenItsTimeIsUp(GameTestHelper h) {
        var victim = player(h, "smith"); victim.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT)); die(victim);
        var bag = onlyBag(h, victim); var sources = h.getLevel().damageSources();
        try {
            bag.hurt(sources.generic(), 1000); bag.hurt(sources.lava(), 1000); bag.hurt(sources.explosion(null, null), 1000);
            h.assertTrue(bag.isAlive() && bag.fireImmune() && bag.ignoreExplosion(null), "Nothing destroys a bag before its time");
            var tag = new CompoundTag(); bag.saveWithoutId(tag);
            var copy = new LootBagEntity(LootBagContent.BAG.get(), h.getLevel()); copy.load(tag);
            h.assertTrue(copy.contents().countItem(Items.IRON_INGOT) == 1 && copy.tier() == LootBagRules.SATCHEL && copy.deadline() == bag.deadline()
                    && copy.opens(victim) && copy.experience() == bag.experience(), "A bag's goods, tier, owner and deadline survive a save");
            bag.settle(bag.deadline() - 1);
            h.assertTrue(bag.isAlive(), "A bag lasts until its deadline");
            bag.settle(bag.deadline());
            h.assertTrue(bag.isRemoved(), "At its deadline the bag and what is left in it are gone");
        } finally { bag.discard(); }
        h.succeed();
    }

    @GameTest(template = "empty") public static void nothingToLoseLeavesNoBag(GameTestHelper h) {
        var pauper = player(h, "pauper"); die(pauper);
        h.assertTrue(bags(h, pauper).isEmpty(), "A player with no goods and no experience leaves no bag");
        var rule = h.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY); boolean previous = rule.get();
        var keeper = player(h, "keeper"); keeper.getInventory().setItem(0, new ItemStack(Items.DIAMOND)); keeper.giveExperienceLevels(5);
        try { rule.set(true, h.getLevel().getServer()); die(keeper); } finally { rule.set(previous, h.getLevel().getServer()); }
        h.assertTrue(bags(h, keeper).isEmpty() && keeper.getInventory().countItem(Items.DIAMOND) == 1, "Keep-inventory keeps the goods with the player and leaves no bag");
        h.succeed();
    }
}
