package dev.civilization;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Loot bags across a server restart and a chunk unload. {@code seed} has three players die in one chunk and stops the
 * server in the same tick: one bag with two hours left, one with a moment left and one fresh. {@code reload} finds the
 * first intact and the second gone, gives the third a minute, waits until the chunk has been saved and dropped from
 * memory and the minute has passed, loads the chunk again and finds only the first.
 */
@EventBusSubscriber(modid = "civilization")
public final class LootBagPersistenceCheck {
    private static final String PHASE = Fixture.phase("lootbag");
    private static final int CHUNK_X = 20, CHUNK_Z = 20, SETTLE = 200;
    private static final long MINUTE = 60000L, HOUR = 60 * MINUTE, WEEK = 7 * 24 * HOUR;
    /** A floor-level cell in the middle of the chunk, on the flat world's stone. */
    private static final BlockPos ORIGIN = new BlockPos(CHUNK_X * 16 + 8, -61, CHUNK_Z * 16 + 8);
    private static final BlockPos LASTING = ORIGIN.west(4), STOPPED = ORIGIN, UNLOADED = ORIGIN.east(4);
    private static final AABB AREA = new AABB(ORIGIN).inflate(7, 4, 7);
    private static int ticks, unforcedAt, reforcedAt;
    /** When the third bag's minute ends, and when its chunk was first seen gone from memory. */
    private static long expires, unloadedAt;
    /** The server has saved the unforced chunk and dropped it, so the next load reads what was saved. */
    private static boolean dropped;

    @SubscribeEvent public static void start(ServerStartedEvent e) {
        ticks = unforcedAt = reforcedAt = 0; expires = unloadedAt = 0; dropped = false;
        if (!PHASE.isEmpty()) e.getServer().overworld().setChunkForced(CHUNK_X, CHUNK_Z, true);
    }
    @SubscribeEvent public static void unloaded(ChunkEvent.Unload e) {
        var at = e.getChunk().getPos();
        if (unforcedAt > 0 && at.x == CHUNK_X && at.z == CHUNK_Z && e.getLevel() instanceof ServerLevel l && l == l.getServer().overworld()) dropped = true;
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if (PHASE.isEmpty()) return;
        var l = e.getServer().overworld(); ticks++; long now = System.currentTimeMillis();
        if (PHASE.equals("seed")) {
            if (ticks != 100) return;
            seed(l, now); verify(l, "as seeded", "bags=3 diamonds=2 iron=5 bread=6 experience=120 loose=0");
            System.out.println("LOOTBAG_SEED_PASS"); e.getServer().halt(false);
        } else if (ticks == SETTLE) {
            verify(l, "across the restart", "bags=2 diamonds=2 iron=5 bread=5 experience=120 loose=0");
            var bag = bagAt(l, UNLOADED); bag.settle(now - HOUR + MINUTE); expires = bag.deadline();
            l.setChunkForced(CHUNK_X, CHUNK_Z, false); unforcedAt = ticks;
        } else if (unforcedAt > 0 && reforcedAt == 0) {
            if (unloadedAt == 0) {
                if (now >= expires) throw new IllegalStateException("The bags' chunk did not unload within the minute the bag had");
                if (dropped && l.getEntitiesOfClass(LootBagEntity.class, AREA).isEmpty()) unloadedAt = now;
            } else if (now > expires) { l.setChunkForced(CHUNK_X, CHUNK_Z, true); reforcedAt = ticks; }
        } else if (reforcedAt > 0 && ticks == reforcedAt + SETTLE) {
            verify(l, "across the chunk unload", "bags=1 diamonds=2 iron=5 bread=3 experience=120 loose=0");
            System.out.println("LOOTBAG_RELOAD_PASS unloaded_for_ticks=" + (reforcedAt - unforcedAt)); e.getServer().halt(false);
        }
    }

    private static void seed(ServerLevel l, long now) {
        if (!l.getBlockState(ORIGIN.below()).is(Blocks.STONE) || !l.getBlockState(ORIGIN).isAir()) throw new IllegalStateException("The fixture floor is not where the flat world should put it");
        var lasting = LootBagGameTests.player(l, "lasting", LASTING.getBottomCenter());
        lasting.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 2)); lasting.getInventory().setItem(1, new ItemStack(Items.IRON_INGOT, 5));
        lasting.getInventory().setItem(2, new ItemStack(Items.BREAD, 3)); lasting.giveExperienceLevels(10);
        LootBagGameTests.die(lasting); bagAt(l, LASTING).settle(now - WEEK + 2 * HOUR);
        var stopped = LootBagGameTests.player(l, "stopped", STOPPED.getBottomCenter());
        stopped.getInventory().setItem(0, new ItemStack(Items.BREAD));
        LootBagGameTests.die(stopped); bagAt(l, STOPPED).settle(now - HOUR + 1);
        var unloaded = LootBagGameTests.player(l, "unloaded", UNLOADED.getBottomCenter());
        unloaded.getInventory().setItem(0, new ItemStack(Items.BREAD, 2));
        LootBagGameTests.die(unloaded);
    }

    private static LootBagEntity bagAt(ServerLevel l, BlockPos at) {
        var found = l.getEntitiesOfClass(LootBagEntity.class, new AABB(at).inflate(1, 2, 1));
        if (found.size() != 1) throw new IllegalStateException("Expected one bag at " + at.toShortString() + ", found " + found.size());
        return found.getFirst();
    }
    private static void verify(ServerLevel l, String when, String expected) {
        int diamonds = 0, iron = 0, bread = 0, experience = 0;
        var bags = l.getEntitiesOfClass(LootBagEntity.class, AREA);
        for (var bag : bags) {
            diamonds += bag.contents().countItem(Items.DIAMOND); iron += bag.contents().countItem(Items.IRON_INGOT);
            bread += bag.contents().countItem(Items.BREAD); experience += bag.experience();
        }
        var found = "bags=" + bags.size() + " diamonds=" + diamonds + " iron=" + iron + " bread=" + bread + " experience=" + experience
                + " loose=" + l.getEntitiesOfClass(ItemEntity.class, AREA).size();
        if (!found.equals(expected)) throw new IllegalStateException("Loot bags changed " + when + ": found " + found + ", expected " + expected);
        var lasting = bagAt(l, LASTING); long left = lasting.deadline() - System.currentTimeMillis();
        var stranger = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "stranger"));
        if (lasting.tier() != LootBagRules.STRONGBOX || left <= HOUR || left > 2 * HOUR || !lasting.opens(stranger))
            throw new IllegalStateException("The lasting bag changed " + when + ": tier " + lasting.tier() + ", " + left / MINUTE + " minutes left, open to a stranger " + lasting.opens(stranger));
    }
}
