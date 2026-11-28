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
 * Foam on water: a patch of flecks lying flat on the surface. It rides the water's current ({@link RiverCurrent}),
 * keeps for a moment whatever motion of its own it was thrown with, slides down where the surface drops and
 * dissolves over its life. A river's drift ({@link RiverDrift}) and a hull's wake ({@link HullWake}) are both laid
 * from it. The client's own: nothing is sent or saved.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Foam extends Particle {
    /** Lifted this far off the water so the two never fight for the same depth. */
    private static final float LIFT = .02f;
    /** A fleck's side in blocks: its eight pixels at the 32-pixel block of the pack's textures. */
    private static final float FLECK = .25f;
    /** Ticks a patch takes to appear. */
    private static final int APPEAR = 10;
    /** The share of its own motion a patch keeps each tick, as the water takes the rest. */
    private static final double KEEPS = .97;
    private static int afloat, ticked;

    // Each fleck: blocks along the patch's motion and across it from the patch's centre, and its opacity
    private final float[] flecks;
    private final TextureAtlasSprite[] sprites;
    private final float strength;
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
     * The height of the water's surface in the column at (x, z), looked for from y: the top of the water there,
     * followed up through as many as {@code above} blocks of water over it, or the water within two blocks under
     * it. NaN where there is none.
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
        return at.getY() + water.getHeight(level, at);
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
        Minecraft.getInstance().particleEngine.add(new Foam(level, x, surface, z, ownX, ownZ, life, strength, size));
        return true;
    }

    private Foam(ClientLevel level, double x, double y, double z, double ownX, double ownZ, int life, float strength, float size) {
        super(level, x, y, z);
        this.ownX = ownX;
        this.ownZ = ownZ;
        this.strength = strength;
        lifetime = life;
        hasPhysics = false;
        heading(ownX, ownZ);
        var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        int count = Math.round((3 + random.nextInt(5)) * size);
        float wide = Mth.sqrt(size);
        flecks = new float[count * 3];
        sprites = new TextureAtlasSprite[count];
        for (int k = 0; k < count; k++) {
            flecks[k * 3] = (float) random.nextGaussian() * .32f * wide;
            flecks[k * 3 + 1] = (float) random.nextGaussian() * .11f * wide;
            flecks[k * 3 + 2] = .16f + random.nextFloat() * .22f;
            sprites[k] = atlas.getSprite(ResourceLocation.withDefaultNamespace("generic_" + (2 + random.nextInt(6))));
        }
    }

    // The patch lies drawn out along the way it moves, and keeps its heading once it is at rest
    private void heading(double moveX, double moveZ) {
        double speed = Math.sqrt(moveX * moveX + moveZ * moveZ);
        if (speed > .001) { alongX = (float) (moveX / speed); alongZ = (float) (moveZ / speed); }
    }

    @Override
    public void tick() {
        xo = x; yo = y; zo = z;
        if (age++ >= lifetime) { remove(); return; }
        var flow = RiverCurrent.at(PhotonRivers.lines(level), x, z);
        double moveX = flow.x / 20 + ownX, moveZ = flow.z / 20 + ownZ;
        ownX *= KEEPS;
        ownZ *= KEEPS;
        heading(moveX, moveZ);
        // The patch stays on the surface it floats on, and rides down where that surface drops
        double surface = surface(level, x + moveX, y - .05, z + moveZ, 1);
        if (Double.isNaN(surface)) { remove(); return; }
        setPos(x + moveX, surface, z + moveZ);
        ticked++;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partial) {
        var eye = camera.getPosition();
        float px = (float) (Mth.lerp(partial, xo, x) - eye.x), py = (float) (Mth.lerp(partial, yo, y) - eye.y) + LIFT, pz = (float) (Mth.lerp(partial, zo, z) - eye.z);
        float lived = age + partial, shows = strength * Mth.clamp(lived / APPEAR, 0, 1) * Mth.clamp(1 - lived / lifetime, 0, 1);
        float hx = alongX * FLECK / 2, hz = alongZ * FLECK / 2;
        int light = getLightColor(partial);
        for (int k = 0; k < sprites.length; k++) {
            float cx = px + alongX * flecks[k * 3] - alongZ * flecks[k * 3 + 1], cz = pz + alongZ * flecks[k * 3] + alongX * flecks[k * 3 + 1];
            float alpha = Math.min(1, flecks[k * 3 + 2] * shows);
            var sprite = sprites[k];
            float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
            float[][] corners = {{cx - hx + hz, cz - hz - hx, u0, v0}, {cx - hx - hz, cz - hz + hx, u0, v1}, {cx + hx - hz, cz + hz + hx, u1, v1}, {cx + hx + hz, cz + hz - hx, u1, v0}};
            // Both faces, so the foam is there from under the water too
            for (int c = 0; c < 8; c++) {
                float[] corner = corners[c < 4 ? c : 7 - c];
                buffer.addVertex(corner[0], py, corner[1]).setUv(corner[2], corner[3]).setColor(.84f, .9f, .94f, alpha).setLight(light);
            }
        }
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
}
