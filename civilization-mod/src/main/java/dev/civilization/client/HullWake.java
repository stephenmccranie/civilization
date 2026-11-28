package dev.civilization.client;

import dev.civilization.RiverCurrent;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3d;

/**
 * A hull's bow wave and wake. Along a floating vessel's waterline, an edge driven into the water spills {@link Foam}
 * out past the hull's nearer side and, driven hard, throws spray; an edge drawn away from the water leaves foam
 * churned behind it, spreading from the hull's corners. What counts is each edge's motion through the water, so the same rule makes the wave at
 * the bow, the wake astern, both the other way round in reverse, the wash of a turning hull's quarter, and the small
 * wave on the upstream side of a vessel anchored in a current. The whole hull's motion through the water is heard as
 * its wash, louder and brighter the faster it goes. Any vessel afloat makes them, whatever built it.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class HullWake {
    private HullWake() {}
    /** Blocks from the camera within which a hull's foam is laid. */
    private static final int REACH = 96;
    /** Points along a hull's waterline tried each tick, which bounds the foam one hull can lay. */
    private static final int TRIES = 24;
    /** Blocks a second through the water at which an edge begins to make foam. */
    private static final double STIRS = 1;
    /** Blocks a second at which a driven edge throws spray. */
    private static final double SPRAYS = 5;
    /** Ticks a waterline outline stands before the hull is read again, so building on a vessel shows within two seconds. */
    private static final int STANDS = 40;
    /** The widest waterline layer read, in blocks; a larger vessel makes no foam. */
    private static final int WIDEST = 1 << 16;
    /** Blocks a second through the water at which a hull's wash is at its loudest, and blocks from the hull at which it is gone. */
    private static final double LOUDEST = 10, CARRIES = 32;
    private static final SoundEvent WASH = WaterVoice.sound("hull_wash");

    /** One block face of the hull at the waterline: its block in the vessel and the way the face looks. */
    private record Edge(int x, int z, int outX, int outZ) {}
    private record Outline(int layer, long read, Edge[] edges) {}
    /** Weak keys: an unloaded vessel's outline goes with it. */
    private static final Map<ClientSubLevel, Outline> OUTLINES = new WeakHashMap<>();
    /** Each hull's wash while it sounds. */
    private static final Map<ClientSubLevel, Loop> WASHES = new WeakHashMap<>();
    private static int laid;
    private static float washing, washed;

    /** Patches hulls have laid since the client started. */
    public static int laid() { return laid; }

    /** How hard the hull that washes hardest was washing on the last tick, from not at all at 0 to its loudest at 1. */
    public static float wash() { return washed; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        int tries = switch (mc.options.particles().get()) {
            case ALL -> TRIES;
            case DECREASED -> TRIES / 2;
            case MINIMAL -> 0;
        };
        var container = SubLevelContainer.getContainer(mc.level);
        if (container == null) return;
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        washing = 0;
        for (var hull : container.getAllSubLevels()) {
            if (!hull.isRemoved() && hull.boundingBox().center(new Vector3d()).distanceSquared(camera.x, camera.y, camera.z) < REACH * REACH) stir(mc.level, hull, tries, camera);
        }
        washed = washing;
    }

    private static void stir(ClientLevel level, ClientSubLevel hull, int tries, Vec3 ear) {
        var box = hull.boundingBox();
        var centre = box.center(new Vector3d());
        double water = Foam.surface(level, centre.x, box.minY() + .5, centre.z, Mth.ceil(box.maxY() - box.minY()) + 1);
        var lines = PhotonRivers.lines(level);
        var now = hull.logicalPose();
        var before = hull.lastPose();
        // The hull's own motion through the water, heard from the nearest of the hull: all round a listener aboard
        var within = now.transformPositionInverse(new Vector3d(centre));
        var way = centre.sub(before.transformPosition(within), new Vector3d()).mul(20);
        way.y = 0;
        float wash = Double.isNaN(water) ? 0 : (float) Mth.clamp((way.sub(RiverCurrent.at(lines, centre.x, centre.z)).length() - STIRS) / (LOUDEST - STIRS), 0, 1);
        washing = Math.max(washing, wash);
        var near = new Vec3(Mth.clamp(ear.x, box.minX(), box.maxX()), Mth.clamp(ear.y, box.minY(), box.maxY()), Mth.clamp(ear.z, box.minZ(), box.maxZ()));
        WASHES.compute(hull, (h, loop) -> WaterVoice.heard(loop, WASH, wash * WaterVoice.carried(near.distanceTo(ear), CARRIES), .9f + .25f * wash, ear, near));
        if (Double.isNaN(water)) return;
        // The height of the water within the vessel, and the layer of its blocks the water stands in
        double line = now.transformPositionInverse(new Vector3d(centre.x, water, centre.z)).y;
        int layer = Mth.floor(line);
        var edges = outline(level, hull, layer).edges;
        if (edges.length == 0) return;
        var random = level.random;
        for (int k = 0; k < tries; k++) {
            var edge = edges[random.nextInt(edges.length)];
            double slide = random.nextDouble() - .5;
            var on = new Vector3d(edge.x + .5 + edge.outX * .5 - edge.outZ * slide, line, edge.z + .5 + edge.outZ * .5 + edge.outX * slide);
            var at = now.transformPosition(new Vector3d(on));
            var out = now.transformNormal(new Vector3d(edge.outX, 0, edge.outZ));
            out.y = 0;
            if (out.lengthSquared() < 1e-6) continue;
            out.normalize();
            // The edge's motion through the water: over the ground, less the water's own
            var through = at.sub(before.transformPosition(new Vector3d(on)), new Vector3d()).mul(20);
            through.y = 0;
            through.sub(RiverCurrent.at(lines, at.x, at.z));
            double into = through.dot(out), speed = through.length();
            if (speed < STIRS) continue;
            // Across the edge's motion, on the side of the hull the edge lies
            double acrossX = -through.z / speed, acrossZ = through.x / speed;
            double aside = (at.x - centre.x) * acrossX + (at.z - centre.z) * acrossZ;
            if (into > STIRS && random.nextDouble() < (into - STIRS) / 6) {
                // Water driven ahead of the hull has nowhere to go but round it: it spills out past the nearer side,
                // carried along a little way and thrown clear
                double side = Math.abs(aside) > .5 ? Math.signum(aside) : random.nextBoolean() ? 1 : -1;
                var spill = new Vector3d(at.x - out.x * .5, water, at.z - out.z * .5);
                for (int step = 0; step < 64 && hull(level, now, layer, spill); step++) spill.add(acrossX * side * .5, 0, acrossZ * side * .5);
                double thrown = side * (1.2 + into * .1);
                if (Foam.lay(level, spill.x + acrossX * side * .3, water - .05, spill.z + acrossZ * side * .3, 1,
                        (through.x * .3 + acrossX * thrown) / 20, (through.z * .3 + acrossZ * thrown) / 20, 40 + random.nextInt(30), 2f, 1.5f)) laid++;
                if (into > SPRAYS) level.addParticle(ParticleTypes.SPLASH, spill.x, water + .1, spill.z, (through.x * .5 + acrossX * thrown) / 20, 0, (through.z * .5 + acrossZ * thrown) / 20);
            } else if (into < -STIRS) {
                // Foam left astern is churned thicker the faster the edge leaves it, drawn a little way after the
                // hull, and spreads from the hull's corners
                double spread = Mth.clamp(aside * .25, -1, 1), churned = (-into - STIRS) / 10;
                for (int patch = Mth.floor(churned) + (random.nextDouble() < churned - Mth.floor(churned) ? 1 : 0); patch > 0; patch--) {
                    // Somewhere along the way the edge came this tick, so a fast hull leaves no gaps
                    double back = random.nextDouble() / 20;
                    if (Foam.lay(level, at.x + out.x * .4 - through.x * back, water - .05, at.z + out.z * .4 - through.z * back, 1,
                            (through.x * .15 + acrossX * spread) / 20, (through.z * .15 + acrossZ * spread) / 20, 90 + random.nextInt(50), 1.6f, 2.2f)) laid++;
                }
            }
        }
    }

    /** Whether the hull has a block at its waterline layer where this point of the world lies. */
    private static boolean hull(ClientLevel level, Pose3dc pose, int layer, Vector3d point) {
        var within = pose.transformPositionInverse(new Vector3d(point));
        return !level.getBlockState(BlockPos.containing(within.x, layer, within.z)).isAir();
    }

    /** The faces of the hull's blocks in one layer that look out on open space, read again once they are stale or the hull sits at another layer. */
    private static Outline outline(ClientLevel level, ClientSubLevel hull, int layer) {
        var known = OUTLINES.get(hull);
        long time = level.getGameTime();
        if (known != null && known.layer == layer && time - known.read < STANDS) return known;
        var edges = new ArrayList<Edge>();
        var box = hull.getPlot().getBoundingBox();
        if (box != null && layer >= box.minY() && layer <= box.maxY() && (long) box.width() * box.length() <= WIDEST) {
            var at = new BlockPos.MutableBlockPos();
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    if (level.getBlockState(at.set(x, layer, z)).isAir()) continue;
                    for (int[] out : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        if (level.getBlockState(at.set(x + out[0], layer, z + out[1])).isAir()) edges.add(new Edge(x, z, out[0], out[1]));
                    }
                }
            }
        }
        var read = new Outline(layer, time, edges.toArray(Edge[]::new));
        OUTLINES.put(hull, read);
        return read;
    }
}
