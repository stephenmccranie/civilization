package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The level the land lies at around the camera, which mist settles on: the height the lowest fiftieth of the surface
 * in loaded chunks within {@link #REACH} chunks lies under, so a valley floor or the sea sets it and a well does not.
 * It is read once a second and followed smoothly; before any chunk has arrived it is the world's sea level.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class LandLevel {
    private static final int REACH = 12;
    private static ClientLevel world;
    private static int age;
    private static float target, before, now;

    private LandLevel() {}

    /** The land's level at a moment between the last two client ticks. */
    public static float at(float partial) {
        return Mth.lerp(partial, before, now);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) {
            world = null;
            return;
        }
        if (mc.level != world) {
            world = mc.level;
            age = 0;
            target = now = world.getSeaLevel();
        }
        var camera = mc.gameRenderer.getMainCamera().getBlockPosition();
        if (age++ % 20 == 0) target = lowestFiftieth(world, camera.getX() >> 4, camera.getZ() >> 4, target);
        before = now;
        now += (target - now) * .05f;
    }

    private static float lowestFiftieth(ClientLevel level, int chunkX, int chunkZ, float unknown) {
        int floor = level.getMinBuildHeight(), samples = 0;
        var atHeight = new int[level.getHeight() + 1];
        for (int x = chunkX - REACH; x <= chunkX + REACH; x++) for (int z = chunkZ - REACH; z <= chunkZ + REACH; z++) {
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            for (int i = 2; i < 16; i += 4) for (int k = 2; k < 16; k += 4) {
                atHeight[Math.clamp(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i, k) + 1 - floor, 0, atHeight.length - 1)]++;
                samples++;
            }
        }
        if (samples == 0) return unknown;
        int below = 0, height = 0;
        while ((below += atHeight[height]) * 50 < samples) height++;
        return floor + height;
    }
}
