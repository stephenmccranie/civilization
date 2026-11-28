package dev.civilization.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.civilization.RiverCurrent;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Foam on water: a patch of flecks lying on the water's surface and moving with it. Laid on the surface it rides the
 * water's current ({@link RiverCurrent}), keeps for a moment whatever motion of its own it was thrown with, and
 * dissolves over its life; each fleck lies at the height of the water under it and tilts with it, so a patch bends
 * over a brink and down the slope of running water. Poured down the face of falling water it falls with the water to
 * the foot. A river's drift ({@link RiverDrift}), a hull's wake ({@link HullWake}) and white water
 * ({@link WhiteWater}) are all made of it. The client's own: nothing is sent or saved.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Foam extends Particle {
    /** Lifted this far off the water so the two never fight for the same depth. */
    private static final float LIFT = .02f;
    /** A fleck's side in blocks: its eight pixels at the 32-pixel block of the pack's textures. */
    private static final float FLECK = .25f;
    /** Ticks a patch takes to appear. */
    private static final int APPEAR = 4;
    /** The share of its own motion a patch keeps each tick, as the water takes the rest. */
    private static final double KEEPS = .97;
    /** Blocks a tick foam falls down the face of falling water. */
    static final double FALLS = .4;
    private static int afloat, ticked;

    // Each fleck: blocks along the patch's motion and across it from the patch's centre, and its opacity
    private final float[] flecks;
    private final TextureAtlasSprite[] sprites;
    // The height of the water under each fleck's rear and fore edges, on this tick and the last
    private final float[] lies, lay;
    // The furthest any fleck reaches along the patch from its centre
    private final float reach;
    private final float strength;
    // The way the face it falls down looks, for foam poured down one, and the height of that face's foot
    private final int faceX, faceZ;
    private final double foot;
    private double ownX, ownZ;
    private float alongX = 1, alongZ;

    /** Patches afloat on the last tick. */
    public static int afloat() { return afloat; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        afloat = ticked;
        ticked = 0;
    }

    /**
     * The height of the water's surface at (x, z), looked for from y: the top of the water there, followed up
     * through as many as {@code above} blocks of water over it, or the water within two blocks under it. It is the
     * height the game draws there: level where the water beside it stands as high, and sloping between the corners
     * of its block where it does not. NaN where there is none.
     */
    static double surface(ClientLevel level, double x, double y, double z, int above) {
        var at = BlockPos.containing(x, y, z).mutable();
        if (level.getFluidState(at).is(FluidTags.WATER)) {
            for (int k = 0; k < above && level.getFluidState(at.above()).is(FluidTags.WATER); k++) at.move(Direction.UP);
        } else {
            for (int k = 0; k < 2 && !level.getFluidState(at).is(FluidTags.WATER); k++) at.move(Direction.DOWN);
        }
        var water = level.getFluidState(at);
        if (!water.is(FluidTags.WATER) || level.getFluidState(at.above()).is(FluidTags.WATER)) return Double.NaN;
        float own = water.getOwnHeight(), north = beside(level, at.north()), south = beside(level, at.south()), east = beside(level, at.east()), west = beside(level, at.west());
        if (north == own && south == own && east == own && west == own) return at.getY() + own;
        return at.getY() + Mth.lerp2(x - at.getX(), z - at.getZ(), corner(level, own, north, west, at.north().west()), corner(level, own, north, east, at.north().east()),
                corner(level, own, south, west, at.south().west()), corner(level, own, south, east, at.south().east()));
    }

    /** The height a block lends the corners it shares, as the game draws water: its own water's, full under more water, none for open space, and no part in it for a solid block. */
    private static float beside(ClientLevel level, BlockPos at) {
        var state = level.getBlockState(at);
        if (state.getFluidState().is(FluidTags.WATER)) return level.getFluidState(at.above()).is(FluidTags.WATER) ? 1 : state.getFluidState().getOwnHeight();
        return state.isSolid() ? -1 : 0;
    }

    /** The height of the corner a block of water shares with two neighbours and the block diagonally between them, as the game draws it: nearly full water outweighs shallow tenfold. */
    private static float corner(ClientLevel level, float own, float one, float other, BlockPos diagonal) {
        if (one >= 1 || other >= 1) return 1;
        float between = one > 0 || other > 0 ? beside(level, diagonal) : -1;
        if (between >= 1) return 1;
        float sum = 0, weight = 0;
        for (float height : new float[]{own, one, other, between}) {
            if (height < 0) continue;
            float counts = height >= .8f ? 10 : 1;
            sum += height * counts;
            weight += counts;
        }
        return sum / weight;
    }

    /**
     * Lays a patch on the surface found from (x, y, z) as {@link #surface} finds it, moving through the water at
     * (ownX, ownZ) blocks a tick, to last {@code life} ticks at {@code strength} times a fleck's own opacity, with
     * {@code size} times an ordinary patch's flecks over as many times its area. Tells whether there was water to
     * lay it on.
     */
    static boolean lay(ClientLevel level, double x, double y, double z, int above, double ownX, double ownZ, int life, float strength, float size) {
        double surface = surface(level, x, y, z, above);
        if (Double.isNaN(surface)) return false;
        Minecraft.getInstance().particleEngine.add(new Foam(level, x, surface, z, ownX, ownZ, life, strength, size, 0, 0, 0));
        return true;
    }

    /**
     * Pours a patch down a face of falling water that looks the way (faceX, faceZ), from (x, y, z) on that face to
     * its foot at the height {@code foot}, appearing as it goes over and whitest as it lands.
     */
    static void pour(ClientLevel level, double x, double y, double z, int faceX, int faceZ, double foot, float strength, float size) {
        // Its life is not what ends it: it is still near its whitest when it reaches the foot
        int life = 4 * Mth.ceil((y - foot) / FALLS);
        Minecraft.getInstance().particleEngine.add(new Foam(level, x + faceX * LIFT, y, z + faceZ * LIFT, 0, 0, life, strength, size, faceX, faceZ, foot));
    }

    private Foam(ClientLevel level, double x, double y, double z, double ownX, double ownZ, int life, float strength, float size, int faceX, int faceZ, double foot) {
        super(level, x, y, z);
        this.ownX = ownX;
        this.ownZ = ownZ;
        this.strength = strength;
        this.faceX = faceX;
        this.faceZ = faceZ;
        this.foot = foot;
        lifetime = life;
        hasPhysics = false;
        heading(ownX, ownZ);
        var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        int count = Math.round((3 + random.nextInt(5)) * size);
        float wide = Mth.sqrt(size), furthest = 0;
        flecks = new float[count * 3];
        sprites = new TextureAtlasSprite[count];
        lies = new float[count * 2];
        lay = new float[count * 2];
        for (int k = 0; k < count; k++) {
            flecks[k * 3] = (float) random.nextGaussian() * .32f * wide;
            flecks[k * 3 + 1] = (float) random.nextGaussian() * .11f * wide;
            flecks[k * 3 + 2] = .16f + random.nextFloat() * .22f;
            sprites[k] = atlas.getSprite(ResourceLocation.withDefaultNamespace("generic_" + (2 + random.nextInt(6))));
            furthest = Math.max(furthest, Math.abs(flecks[k * 3]));
        }
        reach = furthest + FLECK / 2;
        if (!pouring()) {
            settle();
            System.arraycopy(lies, 0, lay, 0, lies.length);
        }
    }

    private boolean pouring() { return faceX != 0 || faceZ != 0; }

    // The patch lies drawn out along the way it moves, and keeps its heading once it is at rest
    private void heading(double moveX, double moveZ) {
        double speed = Math.sqrt(moveX * moveX + moveZ * moveZ);
        if (speed > .001) { alongX = (float) (moveX / speed); alongZ = (float) (moveZ / speed); }
    }

    // The water's height this far along the patch and across it from its centre: the centre's own where there is none
    private float under(double along, double across) {
        double surface = surface(level, x + alongX * along - alongZ * across, y - .05, z + alongZ * along + alongX * across, 1);
        return Double.isNaN(surface) ? (float) y : (float) surface;
    }

    // Lays each fleck on the water under it. A patch whose two ends lie as high as its middle is on level water
    private void settle() {
        float middle = (float) y;
        boolean even = under(-reach, 0) == middle && under(reach, 0) == middle;
        for (int k = 0; k < sprites.length; k++) {
            lies[k * 2] = even ? middle : under(flecks[k * 3] - FLECK / 2, flecks[k * 3 + 1]);
            lies[k * 2 + 1] = even ? middle : under(flecks[k * 3] + FLECK / 2, flecks[k * 3 + 1]);
        }
    }

    @Override
    public void tick() {
        xo = x; yo = y; zo = z;
        if (age++ >= lifetime) { remove(); return; }
        if (pouring()) {
            if (y - FALLS < foot) remove();
            else setPos(x, y - FALLS, z);
            return;
        }
        var flow = RiverCurrent.at(PhotonRivers.lines(level), x, z);
        double moveX = flow.x / 20 + ownX, moveZ = flow.z / 20 + ownZ;
        ownX *= KEEPS;
        ownZ *= KEEPS;
        heading(moveX, moveZ);
        // The patch stays on the surface it floats on, and rides down where that surface drops
        double surface = surface(level, x + moveX, y - .05, z + moveZ, 1);
        if (Double.isNaN(surface)) { remove(); return; }
        setPos(x + moveX, surface, z + moveZ);
        System.arraycopy(lies, 0, lay, 0, lies.length);
        settle();
        ticked++;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partial) {
        var eye = camera.getPosition();
        // The patch's plane: along the way it moves and across that. Poured foam hangs on its face; foam afloat lies
        // on the water, each fleck's rear and fore edge at the height of the water under it
        boolean pouring = pouring();
        float ax = pouring ? 0 : alongX, az = pouring ? 0 : alongZ, bx = pouring ? -faceZ : -alongZ, bz = pouring ? faceX : alongX;
        float px = (float) (Mth.lerp(partial, xo, x) - eye.x), py = (float) (Mth.lerp(partial, yo, y) - eye.y), pz = (float) (Mth.lerp(partial, zo, z) - eye.z);
        float lived = age + partial, shows = strength * Mth.clamp(lived / APPEAR, 0, 1) * Mth.clamp(1 - lived / lifetime, 0, 1);
        float half = FLECK / 2, lift = LIFT - (float) eye.y;
        int light = getLightColor(partial);
        for (int k = 0; k < sprites.length; k++) {
            float along = flecks[k * 3], across = flecks[k * 3 + 1];
            float cx = px + ax * along + bx * across, cz = pz + az * along + bz * across;
            float rear = pouring ? py - along + half : Mth.lerp(partial, lay[k * 2], lies[k * 2]) + lift;
            float fore = pouring ? py - along - half : Mth.lerp(partial, lay[k * 2 + 1], lies[k * 2 + 1]) + lift;
            float alpha = Math.min(1, flecks[k * 3 + 2] * shows);
            var sprite = sprites[k];
            float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
            // Each corner: how far along and across from the fleck's middle, and its place in the sprite
            float[][] corners = {{-half, -half, u0, v0}, {-half, half, u0, v1}, {half, half, u1, v1}, {half, -half, u1, v0}};
            // Both faces, so the foam is there from under and behind the water too
            for (int c = 0; c < 8; c++) {
                float[] corner = corners[c < 4 ? c : 7 - c];
                buffer.addVertex(cx + ax * corner[0] + bx * corner[1], corner[0] < 0 ? rear : fore, cz + az * corner[0] + bz * corner[1])
                        .setUv(corner[2], corner[3]).setColor(.84f, .9f, .94f, alpha).setLight(light);
            }
        }
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
}
