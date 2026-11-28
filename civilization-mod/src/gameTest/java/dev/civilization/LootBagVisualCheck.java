package dev.civilization;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A sack, a satchel and a strongbox left by real deaths, then opened and looted through the client's own packets. */
final class LootBagVisualCheck {
    private static final Vec3 SACK = new Vec3(-1.5, 100, .5), SATCHEL = new Vec3(.5, 100, .5), STRONGBOX = new Vec3(2.5, 100, .5);
    private static int ticks, experienceBefore;
    private static volatile Throwable failure;
    private static volatile boolean looted;

    private static void server(Minecraft mc, Runnable action) { mc.getSingleplayerServer().execute(() -> { try { action.run(); } catch (Throwable t) { failure = t; } }); }
    private static LootBagEntity seen(Minecraft mc, int tier) {
        var found = mc.level.getEntitiesOfClass(LootBagEntity.class, mc.player.getBoundingBox().inflate(8), bag -> bag.tier() == tier);
        if (found.size() != 1) throw new IllegalStateException("The client sees " + found.size() + " bags of tier " + tier);
        return found.getFirst();
    }
    private static void stand(Minecraft mc, double z, float yaw, float pitch) {
        server(mc, () -> { var p = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); p.teleportTo(mc.getSingleplayerServer().overworld(), .5, 100, z, java.util.Set.of(), yaw, pitch); });
    }
    private static void dies(ServerLevel level, String name, Vec3 at, int levels, ItemStack... carried) {
        var player = LootBagGameTests.player(level, name, at);
        for (int i = 0; i < carried.length; i++) player.getInventory().setItem(i, carried[i]);
        // Facing north, so each bag turns its front to the camera standing north of it.
        player.setYRot(180); player.giveExperienceLevels(levels); LootBagGameTests.die(player);
    }

    static void tick(Minecraft mc) {
        ticks++; if (failure != null) throw new IllegalStateException("Loot bag visual check", failure);
        if (ticks == 100) {
            mc.options.hideGui = true; mc.options.fov().set(65); mc.options.pauseOnLostFocus = false; mc.options.guiScale().set(3);
            server(mc, () -> {
                var l = mc.getSingleplayerServer().overworld(); l.setDayTime(6000);
                var p = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                for (int x = -6; x <= 6; x++) for (int z = -14; z <= 8; z++) {
                    l.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.STONE_BRICKS.defaultBlockState());
                    for (int y = 100; y <= 106; y++) l.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); p.setHealth(p.getMaxHealth()); p.getInventory().clearContent();
                p.teleportTo(l, .5, 100, -2, java.util.Set.of(), 0, 30); experienceBefore = p.totalExperience;
                dies(l, "Farmer", SACK, 0, new ItemStack(Items.BREAD, 3), new ItemStack(Items.OAK_PLANKS, 8));
                dies(l, "Smith", SATCHEL, 0, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.BREAD));
                dies(l, "Banker", STRONGBOX, 30, new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.GOLD_INGOT, 4), new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.BREAD));
            });
        }
        if (ticks == 170) { seen(mc, LootBagRules.SACK); seen(mc, LootBagRules.SATCHEL); seen(mc, LootBagRules.STRONGBOX); shot(mc, "tiers"); stand(mc, 3, 180, 30); }
        if (ticks == 200) { shot(mc, "behind"); stand(mc, -12, 0, 6); }
        if (ticks == 230) { shot(mc, "far"); stand(mc, -2, 0, 30); }
        if (ticks == 255) mc.gameMode.interact(mc.player, seen(mc, LootBagRules.STRONGBOX), InteractionHand.MAIN_HAND);
        if (ticks == 280) {
            if (!(mc.screen instanceof ContainerScreen) || !(mc.player.containerMenu instanceof LootBagMenu menu) || !menu.getSlot(0).getItem().is(Items.DIAMOND_SWORD) || !menu.getSlot(1).getItem().is(Items.GOLD_INGOT))
                throw new IllegalStateException("The bag's goods did not reach the client's screen");
            shot(mc, "open");
            mc.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, mc.player);
            mc.gameMode.handleInventoryMouseClick(menu.containerId, 1, 0, ClickType.QUICK_MOVE, mc.player);
        }
        if (ticks == 295) { shot(mc, "taken"); mc.player.closeContainer(); }
        if (ticks == 320) {
            // With the gold and diamond taken, the client sees a second satchel where the strongbox lay.
            var bags = mc.level.getEntitiesOfClass(LootBagEntity.class, mc.player.getBoundingBox().inflate(8));
            if (bags.size() != 3 || bags.stream().filter(bag -> bag.tier() == LootBagRules.SATCHEL).count() != 2 || bags.stream().anyMatch(bag -> bag.tier() == LootBagRules.STRONGBOX))
                throw new IllegalStateException("The looted strongbox's new tier did not reach the client");
            shot(mc, "looted");
            server(mc, () -> {
                var p = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                if (p.getInventory().countItem(Items.DIAMOND_SWORD) != 1 || p.getInventory().countItem(Items.GOLD_INGOT) != 4 || p.totalExperience - experienceBefore != 1047)
                    throw new IllegalStateException("The looter did not receive the sword, the gold and the experience exactly once");
                looted = true;
            });
        }
        if (ticks > 330 && looted) { com.mojang.logging.LogUtils.getLogger().info("LOOT BAGS VERIFIED"); mc.stop(); }
    }
    private static void shot(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "lootbag-" + name + ".png", mc.getMainRenderTarget(), m -> {}); }
}
