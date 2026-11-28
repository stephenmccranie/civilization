package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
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
 * a step in a river's bed or down a fall, however that water came to be there. There the water is white from the
 * brink down: {@link Foam} is churned on the water as it goes over, poured down the face it falls and churned thick
 * where it lands, thrown on the way it runs; {@link Spray} is thrown up where it lands, higher the further it fell,
 * and from a fall of three blocks or more mist billows up and is seen from as far as the water is read; and the
 * water rushes. All the water falling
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
    /** Patches of foam poured on each block of a fall's face, a block wide, and laid each sweep on each block of water going over a brink. */
    private static final double POURS = 3;
    private static final int OVER = 3;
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
    private static int row = REACH + 1, laid, misted;

    /** The levels the rush of white water and the rumble of falling water are heard at now, each from none at 0 to full at 1. */
    public static float rush() { return rushing; }
    public static float rumble() { return rumbling; }

    /** Patches of foam white water has churned, and puffs of mist it has raised, since the client started. */
    public static int laid() { return laid; }
    public static int misted() { return misted; }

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
                if (random.nextDouble() >= foams) continue;
                int lowerX = x + runs.getStepX(), lowerZ = z + runs.getStepZ(), fell = Math.min(drop, RUMBLES);
                double foot = Foam.surface(level, lowerX + .5, top - drop + .5, lowerZ + .5, 0);
                // Mist billows up from where a fall of three blocks or more lands, bigger and higher the further it
                // fell, and is raised as far off as the water is read: it is what shows a fall from a distance
                for (int puffs = some(random, (fell - 2) / 8.0); puffs > 0; puffs--) {
                    double out = random.nextDouble() * 1.5, sets = random.nextDouble() * .03;
                    Spray.mist(level, lowerX + random.nextDouble() + runs.getStepX() * out, foot + random.nextDouble() * .5, lowerZ + random.nextDouble() + runs.getStepZ() * out,
                            runs.getStepX() * sets + (random.nextDouble() - .5) * .02, (.014 + .005 * fell) * (.6 + .4 * random.nextDouble()), runs.getStepZ() * sets + (random.nextDouble() - .5) * .02, .8f + fell * .05f);
                    misted++;
                }
                if (away2 > FOAMS * FOAMS) continue;
                // Drops are thrown up and out from where the water lands, more and higher the further it fell
                for (int drops = Math.min(fell, 12); drops > 0; drops--) {
                    double out = (.03 + .02 * Math.sqrt(fell)) * random.nextDouble();
                    Spray.drop(level, lowerX + random.nextDouble(), foot + .05, lowerZ + random.nextDouble(),
                            runs.getStepX() * out + (random.nextDouble() - .5) * .08, (.1 + .07 * Math.sqrt(fell)) * (.5 + .5 * random.nextDouble()), runs.getStepZ() * out + (random.nextDouble() - .5) * .08);
                }
                // Foam from the brink down: on the water as it goes over, and thick where it lands, the more the further it fell
                for (int over = OVER; over > 0; over--) churn(level, x, top, z, runs, random.nextDouble() - .5);
                for (int landed = 4 + Math.min(drop, RUSHES) / 2; landed > 0; landed--) churn(level, lowerX, top - drop, lowerZ, runs, random.nextDouble() * .6 - .5);
                // And poured down the face between the two: each sweep pours what the last has fallen clear of, so
                // a fall is white from brink to foot whatever its height. Water that slopes down to the water below
                // has next to no face
                double brink = Foam.surface(level, x + .5 + runs.getStepX() * .45, top + .5, z + .5 + runs.getStepZ() * .45, 0);
                double clear = Math.min(brink - foot, (2 * REACH + 1) * Foam.FALLS);
                for (int pours = some(random, clear * POURS); pours > 0; pours--) {
                    double aside = random.nextDouble() - .5;
                    Foam.pour(level, x + .5 + runs.getStepX() * .5 - runs.getStepZ() * aside, brink - random.nextDouble() * clear, z + .5 + runs.getStepZ() * .5 + runs.getStepX() * aside,
                            runs.getStepX(), runs.getStepZ(), foot, 2.6f, 1.5f);
                    laid++;
                }
            }
        }
    }

    /** A whole number that comes on average to this many: the fraction is its chance of one more. None for less than nothing. */
    private static int some(RandomSource random, double many) {
        return Mth.floor(many) + (random.nextDouble() < many - Mth.floor(many) ? 1 : 0);
    }

    /** One patch of foam in this block of water, {@code along} blocks from its middle the way the water runs, and thrown on that way. */
    private static void churn(ClientLevel level, int x, int y, int z, Direction runs, double along) {
        var random = level.random;
        double aside = random.nextDouble() - .5;
        if (Foam.lay(level, x + .5 + runs.getStepX() * along - runs.getStepZ() * aside, y + .5, z + .5 + runs.getStepZ() * along + runs.getStepX() * aside, 0,
                runs.getStepX() * THROWN / 20, runs.getStepZ() * THROWN / 20, 25 + random.nextInt(20), 3f, 1.6f)) laid++;
    }
}
