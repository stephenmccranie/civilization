package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Water drips from the rock overhead where the air underground is damp ({@link Land#damp}): the drop that falls from
 * a dripstone, which hangs, falls, splashes and is heard, so a wet passage is known by ear before any light shows it.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Drips {
    private static final int REACH = 8, RISE = 6;
    /** Places tried each tick in wholly damp air; one in the open air under rock becomes a drop. */
    private static final float RATE = .12f;

    private Drips() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var random = mc.level.random;
        if (random.nextFloat() >= RATE * Land.damp(1) * Land.underground(1)) return;
        var camera = mc.gameRenderer.getMainCamera().getBlockPosition();
        var at = new BlockPos.MutableBlockPos(camera.getX() + random.nextInt(2 * REACH + 1) - REACH, camera.getY(), camera.getZ() + random.nextInt(2 * REACH + 1) - REACH);
        if (!mc.level.getBlockState(at).isAir()) return;
        for (int risen = 0; risen < RISE && mc.level.getBlockState(at.above()).isAir(); risen++) at.move(Direction.UP);
        if (!mc.level.getBlockState(at.above()).canOcclude()) return;
        mc.level.addParticle(ParticleTypes.DRIPPING_DRIPSTONE_WATER, at.getX() + random.nextDouble(), at.getY() + .9375, at.getZ() + random.nextDouble(), 0, 0, 0);
    }
}
