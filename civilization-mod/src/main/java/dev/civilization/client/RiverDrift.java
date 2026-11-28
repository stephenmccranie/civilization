package dev.civilization.client;

import dev.civilization.RiverCurrent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * A river's current, seen and heard: {@link Foam} is laid on running water under the open sky, most where it runs
 * fastest, and rides the same {@link RiverCurrent} that carries vessels, worked out from the lines the server sent.
 * What drifts past shows how the water will push a hull. The river murmurs too, most on it or on its bank.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class RiverDrift {
    private RiverDrift() {}
    /** Blocks from the camera within which foam is laid, thickest close by. */
    private static final int REACH = 40;
    /** Columns of water tried each tick for a new patch; with a patch's life this bounds how many drift at once. */
    private static final int TRIES = 6;
    /** The level of the river's murmur on its own water, and the blocks from it at which the murmur is gone. */
    private static final float MURMURS = .5f;
    private static final double CARRIES = 40;
    private static final SoundEvent MURMUR = WaterVoice.sound("river_run");
    private static Loop murmur;
    private static float murmuring;
    private static int laid;

    /** Patches the drift has laid since the client started. */
    public static int laid() { return laid; }

    /** The level the river's murmur is heard at now, from none at 0. */
    public static float murmur() { return murmuring; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var lines = PhotonRivers.lines(mc.level);
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        var water = nearest(mc.level, lines, camera);
        murmuring = water == null ? 0 : MURMURS * WaterVoice.carried(water.distanceTo(camera), CARRIES);
        murmur = WaterVoice.heard(murmur, MURMUR, murmuring, 1, camera, water == null ? camera : water);
        if (lines.length == 0) return;
        int tries = switch (mc.options.particles().get()) {
            case ALL -> TRIES;
            case DECREASED -> TRIES / 2;
            case MINIMAL -> 0;
        };
        var random = mc.level.random;
        for (int k = 0; k < tries; k++) {
            double bearing = random.nextDouble() * Math.PI * 2, range = random.nextDouble() * REACH;
            double x = camera.x + Math.cos(bearing) * range, z = camera.z + Math.sin(bearing) * range;
            // Faster water carries more foam
            if (RiverCurrent.at(lines, x, z).length() < random.nextDouble() * RiverCurrent.SPEED) continue;
            double top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) - .5;
            if (Foam.lay(mc.level, x, top, z, 0, 0, 0, 100 + random.nextInt(80), 1.5f, 1)) laid++;
        }
    }

    /** The nearest water of the nearest river, at its surface: the listener's own place across the channel, held within the river's banks. Null where no river is known. */
    private static Vec3 nearest(ClientLevel level, float[][] lines, Vec3 ear) {
        double[] channel = RiverCurrent.channel(lines, ear.x, ear.z);
        if (channel == null) return null;
        double acrossX = ear.x - channel[0], acrossZ = ear.z - channel[1], across = Math.sqrt(acrossX * acrossX + acrossZ * acrossZ);
        double within = across > 0 ? Math.min(1, channel[2] * .8 / across) : 0;
        double x = channel[0] + acrossX * within, z = channel[1] + acrossZ * within;
        return new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)), z);
    }
}
