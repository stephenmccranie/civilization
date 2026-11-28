package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * White water, seen and heard by one rule: wherever the surface of the water drops to lower water beside it, as over
 * a step in a river's bed or down a fall, however that water came to be there. There {@link Foam} is churned where
 * the water lands, thrown on the way it runs, and poured down the face of a fall, and the water rushes. All the water falling
 * near the listener, by how far it falls, is also what rumbles: one step does not, a run of rapids begins to, and a
 * cascade or a sheer fall rumbles deep and is heard from much further than its rush. So a steep river is white and
 * loud where a lowland one is neither, and a great fall is heard before it is seen. The water is what the client has
 * loaded under the open sky: nothing is sent or saved.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class WhiteWater {
    private WhiteWater() {}
    /** Chunks each way from the camera read for white water: the whole square in one sweep of a row a tick. */
    private static final int REACH = 6;
    /** Blocks from the camera within which white water is given its foam. */
    private static final double FOAMS = 48;
    /** Blocks a second at which foam is thrown the way its water runs. */
    private static final double THROWN = .6;
    /** Patches of foam poured on each block of a fall's face, a block wide. */
    private static final double POURS = 3;
    /** Blocks at which the rush and the rumble are heard at half their strength close by. */
    private static final double RUSH_CARRIES = 12, RUMBLE_CARRIES = 32;
    /** Blocks of drop beyond which water rushes no louder, and beyond which it rumbles no louder. */
    private static final int RUSHES = 16, RUMBLES = 24;
    /** Blocks of drop, over all the water heard, at which the rush and the rumble are at half their full level. */
    private static final double RUSH_HALF = 60, RUMBLE_HALF = 180;

    /** A sound's water as heard from the listener: how much of it, and where its weight lies. */
    private static final class Heard {
        double sum, x, y, z;

        void add(double weight, double atX, double atY, double atZ) {
            sum += weight; x += weight * atX; y += weight * atY; z += weight * atZ;
        }

        /**
         * The level this much water is heard at: half at {@code half}, never quite full however much there is, and
         * silence under a hundredth. The steeper, the less a little water is heard and the more a great deal is.
         */
        float level(double half, int steep) {
            double strength = Math.pow(sum / half, steep), level = strength / (1 + strength);
            return level < .01 ? 0 : (float) level;
        }

        Vec3 centre(Vec3 otherwise) { return sum > 0 ? new Vec3(x / sum, y / sum, z / sum) : otherwise; }
    }

    private static final SoundEvent RUSH = WaterVoice.sound("white_water"), RUMBLE = WaterVoice.sound("falls_rumble");
    private static Loop rush, rumble;
    private static float rushing, rumbling;
    // The sweep in hand, and what the last whole one heard
    private static Heard rushHearing = new Heard(), rumbleHearing = new Heard(), rushHeard = new Heard(), rumbleHeard = new Heard();
    private static ChunkPos centre = ChunkPos.ZERO;
    private static int row = REACH + 1, laid;

    /** The levels the rush of white water and the rumble of falling water are heard at now, each from none at 0 to full at 1. */
    public static float rush() { return rushing; }
    public static float rumble() { return rumbling; }

    /** Patches of foam white water has churned since the client started. */
    public static int laid() { return laid; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var ear = mc.gameRenderer.getMainCamera().getPosition();
        double foams = switch (mc.options.particles().get()) {
            case ALL -> 1;
            case DECREASED -> .5;
            case MINIMAL -> 0;
        };
        // Reads one more row of chunks; a sweep that has read them all is what is heard until the next has
        if (row > REACH) {
            rushHeard = rushHearing;
            rumbleHeard = rumbleHearing;
            rushHearing = new Heard();
            rumbleHearing = new Heard();
            centre = new ChunkPos(BlockPos.containing(ear));
            row = -REACH;
        }
        for (int across = -REACH; across <= REACH; across++) {
            // Only chunks the client holds: white water never loads one
            if (mc.level.getChunkSource().getChunk(centre.x + across, centre.z + row, ChunkStatus.FULL, false) instanceof LevelChunk chunk) read(mc.level, chunk, ear, foams);
        }
        row++;
        rushing = rushHeard.level(RUSH_HALF, 1);
        rumbling = rumbleHeard.level(RUMBLE_HALF, 2);
        rush = WaterVoice.heard(rush, RUSH, rushing, 1, ear, rushHeard.centre(ear));
        rumble = WaterVoice.heard(rumble, RUMBLE, rumbling, 1, ear, rumbleHeard.centre(ear));
    }

    private static void read(ClientLevel level, LevelChunk chunk, Vec3 ear, double foams) {
        var at = new BlockPos.MutableBlockPos();
        var random = level.random;
        int west = chunk.getPos().getMinBlockX(), north = chunk.getPos().getMinBlockZ();
        for (int x = west; x < west + 16; x++) {
            for (int z = north; z < north + 16; z++) {
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (!chunk.getFluidState(at.set(x, top, z)).is(FluidTags.WATER)) continue;
                // The water here drops to the lowest water beside it, and runs that way
                int drop = 0;
                Direction runs = null;
                for (var side : Direction.Plane.HORIZONTAL) {
                    int lower = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + side.getStepX(), z + side.getStepZ()) - 1;
                    if (top - lower > drop && level.getFluidState(at.set(x + side.getStepX(), lower, z + side.getStepZ())).is(FluidTags.WATER)) {
                        drop = top - lower;
                        runs = side;
                    }
                }
                if (runs == null) continue;
                double atY = top + 1 - drop * .5, away2 = ear.distanceToSqr(x + .5, atY, z + .5);
                rushHearing.add(Math.min(drop, RUSHES) / (1 + away2 / (RUSH_CARRIES * RUSH_CARRIES)), x + .5, atY, z + .5);
                rumbleHearing.add(Math.min(drop, RUMBLES) / (1 + away2 / (RUMBLE_CARRIES * RUMBLE_CARRIES)), x + .5, atY, z + .5);
                if (away2 > FOAMS * FOAMS || random.nextDouble() >= foams) continue;
                // Foam where the water lands, thick enough to lie as a white band along the foot, and more the further it fell
                for (int landed = 4 + Math.min(drop, RUSHES) / 2; landed > 0; landed--) churn(level, x + runs.getStepX(), top - drop, z + runs.getStepZ(), runs);
                // Foam poured down the face the water falls, from under the brink to the water below: each sweep pours
                // what the last has fallen clear of, so the face is white from top to foot whatever its height. One
                // step has next to no face
                double foot = top - drop + .9, clear = Math.min(top - foot, (2 * REACH + 1) * Foam.FALLS), poured = clear * POURS;
                for (int pours = Mth.floor(poured) + (random.nextDouble() < poured - Mth.floor(poured) ? 1 : 0); pours > 0; pours--) {
                    double aside = random.nextDouble() - .5;
                    Foam.pour(level, x + .5 + runs.getStepX() * .5 - runs.getStepZ() * aside, top - random.nextDouble() * clear, z + .5 + runs.getStepZ() * .5 + runs.getStepX() * aside,
                            runs.getStepX(), runs.getStepZ(), foot, 2.6f, 1.5f);
                    laid++;
                }
            }
        }
    }

    /** One patch of foam in this block of water, toward the side the water comes from, thrown on the way it runs. */
    private static void churn(ClientLevel level, int x, int y, int z, Direction runs) {
        var random = level.random;
        double along = random.nextDouble() * .6 - .5, aside = random.nextDouble() - .5;
        if (Foam.lay(level, x + .5 + runs.getStepX() * along - runs.getStepZ() * aside, y + .5, z + .5 + runs.getStepZ() * along + runs.getStepX() * aside, 0,
                runs.getStepX() * THROWN / 20, runs.getStepZ() * THROWN / 20, 25 + random.nextInt(20), 3f, 1.6f)) laid++;
    }
}
