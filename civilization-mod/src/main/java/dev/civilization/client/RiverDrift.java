package dev.civilization.client;

import dev.civilization.RiverCurrent;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * A river's current made visible: {@link Foam} is laid on running water under the open sky, most where it runs
 * fastest, and rides the same {@link RiverCurrent} that carries vessels, worked out from the lines the server sent.
 * What drifts past shows how the water will push a hull.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class RiverDrift {
    private RiverDrift() {}
    /** Blocks from the camera within which foam is laid, thickest close by. */
    private static final int REACH = 40;
    /** Columns of water tried each tick for a new patch; with a patch's life this bounds how many drift at once. */
    private static final int TRIES = 6;
    private static int laid;

    /** Patches the drift has laid since the client started. */
    public static int laid() { return laid; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var lines = PhotonRivers.lines(mc.level);
        if (lines.length == 0) return;
        int tries = switch (mc.options.particles().get()) {
            case ALL -> TRIES;
            case DECREASED -> TRIES / 2;
            case MINIMAL -> 0;
        };
        var camera = mc.gameRenderer.getMainCamera().getPosition();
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
}
