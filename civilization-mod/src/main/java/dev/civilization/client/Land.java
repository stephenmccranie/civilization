package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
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
 * height: {@link #underground(int, int)} of the rock over it and the sky light reaching it. Damp is how near water
 * is, read once a second: a pool, a flooded passage, or a river over or beside the rock. Light is what a mist there
 * would be lit by: the block light at the camera or the brightest thing in the viewer's hands.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Land {
    private static final int REACH = 12;
    /** Solid blocks overhead that make a place wholly underground, the depth Photon's own cave test fades over. */
    public static final int COVER = 13;
    /** Blocks from water at which the air is no longer damp. */
    public static final int WET = 24;
    private static ClientLevel world;
    private static int age;
    private static float levelTarget, levelBefore, levelNow, undergroundBefore, undergroundNow;
    private static float dampTarget, dampBefore, dampNow, lightBefore, lightNow;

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

    /** How damp the air around the camera is, from 1 beside water to 0 with none within {@link #WET} blocks, at a moment between the last two client ticks. */
    public static float damp(float partial) {
        return Mth.lerp(partial, dampBefore, dampNow);
    }

    /** The light at the camera, from 0 to 1, at a moment between the last two client ticks. */
    public static float light(float partial) {
        return Mth.lerp(partial, lightBefore, lightNow);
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
            undergroundNow = dampTarget = dampNow = lightNow = 0;
        }
        var camera = mc.gameRenderer.getMainCamera().getBlockPosition();
        if (age++ % 20 == 0) {
            levelTarget = lowestFiftieth(world, camera.getX() >> 4, camera.getZ() >> 4, levelTarget);
            dampTarget = 1 - blocksFromWater(world, camera) / WET;
        }
        levelBefore = levelNow;
        levelNow += (levelTarget - levelNow) * .05f;
        undergroundBefore = undergroundNow;
        undergroundNow += (underground(solidOverhead(world, camera), world.getBrightness(LightLayer.SKY, camera)) - undergroundNow) * .05f;
        dampBefore = dampNow;
        dampNow += (dampTarget - dampNow) * .05f;
        lightBefore = lightNow;
        lightNow += (Math.max(world.getBrightness(LightLayer.BLOCK, camera), held(mc.player)) / 15f - lightNow) * .2f;
    }

    /** The light, out of 15, of the brightest block the viewer holds. */
    private static int held(LocalPlayer player) {
        int light = 0;
        for (var hand : InteractionHand.values())
            if (player.getItemInHand(hand).getItem() instanceof BlockItem item) light = Math.max(light, item.getBlock().defaultBlockState().getLightEmission());
        return light;
    }

    /** Blocks from a position to the nearest water in the chunks the client holds, looked for no further than {@link #WET}. */
    private static float blocksFromWater(ClientLevel level, BlockPos from) {
        int nearest = WET * WET;
        for (int chunkX = (from.getX() - WET) >> 4; chunkX <= (from.getX() + WET) >> 4; chunkX++)
            for (int chunkZ = (from.getZ() - WET) >> 4; chunkZ <= (from.getZ() + WET) >> 4; chunkZ++) {
                var chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) continue;
                int low = Math.max(level.getMinSection(), (from.getY() - WET) >> 4), high = Math.min(level.getMaxSection() - 1, (from.getY() + WET) >> 4);
                for (int sectionY = low; sectionY <= high; sectionY++) {
                    var section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
                    if (!section.maybeHas(state -> state.getFluidState().is(FluidTags.WATER))) continue;
                    // Every other column: water worth the name is wider than a block.
                    for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z += 2) for (int x = 0; x < 16; x += 2) {
                        int dx = (chunkX << 4) + x - from.getX(), dy = (sectionY << 4) + y - from.getY(), dz = (chunkZ << 4) + z - from.getZ();
                        int distance = dx * dx + dy * dy + dz * dz;
                        if (distance < nearest && section.getFluidState(x, y, z).is(FluidTags.WATER)) nearest = distance;
                    }
                }
            }
        return (float) Math.sqrt(nearest);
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
