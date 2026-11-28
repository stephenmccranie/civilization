package dev.civilization.client;

import dev.civilization.RiverCurrent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The sound of water in the open: three voices, each heard from the way its water lies and as loud as that water is
 * near and plentiful. A river runs wherever one has a current ({@link RiverCurrent}); white water rushes wherever
 * water at the surface is running rather than standing, as over a step in a river's bed, and the more the further it
 * falls; and a fall of three blocks or more adds a rumble that carries much further and grows with its height. So a
 * lowland river murmurs, a steep one rushes, and a great fall is heard before it is seen. The water is what the
 * client has loaded: nothing is sent or saved.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class WaterSounds {
    private WaterSounds() {}
    /** Chunks each way from the listener read for white water and falls: the whole square in one sweep of a row a tick. */
    private static final int REACH = 6;
    /** Blocks from the listener a voice is placed, toward its water: it gives the direction, the level gives the distance. */
    private static final double APART = 3;
    /** Blocks from a river at which it falls silent. */
    private static final double RIVER_CARRIES = 40;
    /** Blocks at which white water and a fall's rumble are heard at half their strength close by. */
    private static final double WHITE_CARRIES = 12, RUMBLE_CARRIES = 24;
    /** Blocks of fall beyond which a fall is no louder, and from which it rumbles. */
    private static final int HIGHEST = 24, RUMBLES = 3;
    /** How much white water and how much fall is heard at half the full level. */
    private static final double WHITE_HALF = 60, RUMBLE_HALF = 300;

    /** A voice's water as heard from the listener: how much of it, and where its weight lies. */
    private static final class Heard {
        double sum, x, y, z;

        void add(double weight, double atX, double atY, double atZ) {
            sum += weight; x += weight * atX; y += weight * atY; z += weight * atZ;
        }

        /** The level this much water is heard at: never quite full however much there is, and silence under a hundredth. */
        float level(double half) {
            double level = sum / (sum + half);
            return level < .01 ? 0 : (float) level;
        }

        Vec3 centre(Vec3 otherwise) { return sum > 0 ? new Vec3(x / sum, y / sum, z / sum) : otherwise; }
    }

    private static final SoundEvent RIVER = sound("river_run"), WHITE = sound("white_water"), RUMBLE = sound("falls_rumble");
    private static Loop river, white, rumble;
    private static float riverLevel, whiteLevel, rumbleLevel;
    // The sweep in hand, and what the last whole one heard
    private static Heard whiteHearing = new Heard(), rumbleHearing = new Heard(), whiteHeard = new Heard(), rumbleHeard = new Heard();
    private static ChunkPos centre = ChunkPos.ZERO;
    private static int row = REACH + 1;

    static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("civilization", name));
    }

    /** The levels the river, the white water and the falls' rumble are heard at now, each from none at 0 to full at 1. */
    public static float river() { return riverLevel; }
    public static float white() { return whiteLevel; }
    public static float rumble() { return rumbleLevel; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        var ear = mc.gameRenderer.getMainCamera().getPosition();
        sweep(mc.level, ear);
        var bank = bank(mc.level, ear);
        double from = bank == null ? RIVER_CARRIES : bank.distanceTo(ear);
        riverLevel = (float) Mth.square(Mth.clamp(1 - from / RIVER_CARRIES, 0, 1));
        whiteLevel = whiteHeard.level(WHITE_HALF);
        rumbleLevel = rumbleHeard.level(RUMBLE_HALF);
        river = voice(river, RIVER, riverLevel, ear, bank == null ? ear : bank);
        white = voice(white, WHITE, whiteLevel, ear, whiteHeard.centre(ear));
        rumble = voice(rumble, RUMBLE, rumbleLevel, ear, rumbleHeard.centre(ear));
    }

    /** One voice kept up at its level, a little way from the listener toward its water. */
    private static Loop voice(Loop loop, SoundEvent sound, float level, Vec3 ear, Vec3 water) {
        var toward = water.subtract(ear);
        double away = toward.length();
        return Loop.sustain(loop, sound, SoundSource.AMBIENT, level, 1, away > APART ? ear.add(toward.scale(APART / away)) : water);
    }

    /** The nearest water of the nearest river, at its surface: the listener's own place across the channel, held within the river's banks. Null where no river is known. */
    private static Vec3 bank(ClientLevel level, Vec3 ear) {
        double[] channel = RiverCurrent.channel(PhotonRivers.lines(level), ear.x, ear.z);
        if (channel == null) return null;
        double acrossX = ear.x - channel[0], acrossZ = ear.z - channel[1], across = Math.sqrt(acrossX * acrossX + acrossZ * acrossZ);
        double within = across > 0 ? Math.min(1, channel[2] * .8 / across) : 0;
        double x = channel[0] + acrossX * within, z = channel[1] + acrossZ * within;
        return new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)), z);
    }

    /** Reads one more row of chunks; a sweep that has read them all is what is heard until the next has. */
    private static void sweep(ClientLevel level, Vec3 ear) {
        if (row > REACH) {
            whiteHeard = whiteHearing;
            rumbleHeard = rumbleHearing;
            whiteHearing = new Heard();
            rumbleHearing = new Heard();
            centre = new ChunkPos(BlockPos.containing(ear));
            row = -REACH;
        }
        for (int across = -REACH; across <= REACH; across++) {
            // Only chunks the client holds: the sound of water never loads one
            if (level.getChunkSource().getChunk(centre.x + across, centre.z + row, ChunkStatus.FULL, false) instanceof LevelChunk chunk) read(chunk, ear);
        }
        row++;
    }

    private static void read(LevelChunk chunk, Vec3 ear) {
        var at = new BlockPos.MutableBlockPos();
        int west = chunk.getPos().getMinBlockX(), north = chunk.getPos().getMinBlockZ();
        for (int x = west; x < west + 16; x++) {
            for (int z = north; z < north + 16; z++) {
                int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                var water = chunk.getFluidState(at.set(x, top, z));
                // Standing water is quiet; water running over the surface is white
                if (!water.is(FluidTags.WATER) || water.isSource()) continue;
                int from = water.getValue(FlowingFluid.FALLING) ? top : top - 1, fall = 0;
                while (fall < HIGHEST && falling(chunk, at.setY(from - fall))) fall++;
                double atY = top + 1 - fall * .5, away2 = ear.distanceToSqr(x + .5, atY, z + .5);
                whiteHearing.add((1 + Math.min(fall, 16)) / (1 + away2 / (WHITE_CARRIES * WHITE_CARRIES)), x + .5, atY, z + .5);
                if (fall >= RUMBLES) rumbleHearing.add(fall * Math.sqrt(fall) / (1 + away2 / (RUMBLE_CARRIES * RUMBLE_CARRIES)), x + .5, atY, z + .5);
            }
        }
    }

    private static boolean falling(LevelChunk chunk, BlockPos at) {
        var water = chunk.getFluidState(at);
        return water.is(FluidTags.WATER) && water.getValue(FlowingFluid.FALLING);
    }
}
