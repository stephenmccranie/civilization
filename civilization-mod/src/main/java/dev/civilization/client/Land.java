package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What the sky needs to know of the land around the camera, read from the chunks the client holds and followed
 * smoothly. Its level is where mist settles: the height the lowest fiftieth of the surface within {@link #REACH}
 * chunks lies under, so a valley floor or the sea sets it and a well does not; it is read once a second, and before
 * any chunk has arrived it is the world's sea level. Underground is how far the camera is from the open air, at any
 * height: {@link #underground(int, int)} of the rock over it and the sky light reaching it.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Land {
    private static final int REACH = 12;
    /** Solid blocks overhead that make a place wholly underground, the depth Photon's own cave test fades over. */
    public static final int COVER = 13;
    private static ClientLevel world;
    private static int age;
    private static float levelTarget, levelBefore, levelNow, undergroundBefore, undergroundNow;

    private Land() {}

    /** The land's level at a moment between the last two client ticks. */
    public static float level(float partial) {
        return Mth.lerp(partial, levelBefore, levelNow);
    }

    /** How far underground the camera is, from 0 in the open to 1, at a moment between the last two client ticks. */
    public static float underground(float partial) {
        return Mth.lerp(partial, undergroundBefore, undergroundNow);
    }

    /** From 0 in the open to 1 under {@link #COVER} solid blocks with no sky light, out of 15, reaching the eye. */
    static float underground(int solidOverhead, int skyLight) {
        return Math.min(solidOverhead, COVER) / (float) COVER * (1 - skyLight / 15f);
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
            levelTarget = levelNow = world.getSeaLevel();
            undergroundNow = 0;
        }
        var camera = mc.gameRenderer.getMainCamera().getBlockPosition();
        if (age++ % 20 == 0) levelTarget = lowestFiftieth(world, camera.getX() >> 4, camera.getZ() >> 4, levelTarget);
        levelBefore = levelNow;
        levelNow += (levelTarget - levelNow) * .05f;
        undergroundBefore = undergroundNow;
        undergroundNow += (underground(solidOverhead(world, camera), world.getBrightness(LightLayer.SKY, camera)) - undergroundNow) * .05f;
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

    /** Solid blocks in the column over a position, counted no further than {@link #COVER}. */
    private static int solidOverhead(ClientLevel level, BlockPos from) {
        var chunk = level.getChunkSource().getChunkNow(from.getX() >> 4, from.getZ() >> 4);
        if (chunk == null) return 0;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, from.getX(), from.getZ()), solid = 0;
        var at = from.mutable();
        for (int y = from.getY() + 1; y <= top && solid < COVER; y++) if (chunk.getBlockState(at.setY(y)).canOcclude()) solid++;
        return solid;
    }
}
