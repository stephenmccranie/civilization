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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * A river's current made visible: patches of foam flecks lie on the water and ride it, most and quickest in mid-channel,
 * turning with the bends, sliding over a drop and fading where the water slows to rest. They follow the same {@link RiverCurrent}
 * that carries vessels, worked out from the lines the server sent, so what drifts past shows how the water will push
 * a hull. The client's own: nothing is sent or saved.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class RiverDrift {
    private RiverDrift() {}
    /** Blocks from the camera within which foam appears, thickest close by. */
    private static final int REACH = 40;
    /** Patches afloat at once. */
    private static final int MOST = 240;
    /** Columns of water tried each tick for a new patch. */
    private static final int TRIES = 6;
    /** Ticks a patch takes to appear and to fade. */
    private static final int FADE = 20;
    /** Slower water than this, in blocks a second, lets its foam fade. */
    private static final double SLACK = .1;
    private static int afloat, ticked;

    /** Patches of foam afloat on the last tick. */
    public static int afloat() { return afloat; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        afloat = ticked;
        ticked = 0;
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
        for (int k = 0; k < tries && afloat < MOST; k++) {
            double bearing = random.nextDouble() * Math.PI * 2, range = random.nextDouble() * REACH;
            double x = camera.x + Math.cos(bearing) * range, z = camera.z + Math.sin(bearing) * range;
            // Faster water carries more foam
            if (RiverCurrent.at(lines, x, z).length() < random.nextDouble() * RiverCurrent.SPEED) continue;
            var top = BlockPos.containing(x, mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) - 1, z);
            var water = mc.level.getFluidState(top);
            if (!water.is(FluidTags.WATER)) continue;
            mc.particleEngine.add(new Patch(mc.level, x, top.getY() + water.getHeight(mc.level, top), z));
            afloat++;
        }
    }

    /** One patch of foam lying flat on the water: a few flecks scattered along the flow, each a texture's worth of pixels across. */
    private static final class Patch extends Particle {
        /** Lifted this far off the water so the two never fight for the same depth. */
        private static final float LIFT = .02f;
        /** A fleck's side in blocks: its eight pixels at the 32-pixel block of the pack's textures. */
        private static final float FLECK = .25f;
        // Each fleck: blocks along the flow and across it from the patch's centre, and its opacity
        private final float[] flecks;
        private final TextureAtlasSprite[] sprites;
        private float alongX = 1, alongZ;

        Patch(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z);
            lifetime = 100 + random.nextInt(80);
            hasPhysics = false;
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
            int count = 3 + random.nextInt(5);
            flecks = new float[count * 3];
            sprites = new TextureAtlasSprite[count];
            for (int k = 0; k < count; k++) {
                flecks[k * 3] = (float) random.nextGaussian() * .32f;
                flecks[k * 3 + 1] = (float) random.nextGaussian() * .11f;
                flecks[k * 3 + 2] = .16f + random.nextFloat() * .22f;
                sprites[k] = atlas.getSprite(ResourceLocation.withDefaultNamespace("generic_" + (2 + random.nextInt(6))));
            }
        }

        @Override
        public void tick() {
            xo = x; yo = y; zo = z;
            if (age++ >= lifetime) { remove(); return; }
            var flow = RiverCurrent.at(PhotonRivers.lines(level), x, z);
            double speed = flow.length();
            if (speed < SLACK) age = Math.max(age, lifetime - FADE);
            else { alongX = (float) (flow.x / speed); alongZ = (float) (flow.z / speed); }
            double nx = x + flow.x / 20, nz = z + flow.z / 20;
            // The patch stays on the surface it floats on, and rides down where that surface drops
            var under = BlockPos.containing(nx, y - .05, nz);
            var water = level.getFluidState(under);
            if (!water.is(FluidTags.WATER)) {
                under = under.below();
                water = level.getFluidState(under);
                if (!water.is(FluidTags.WATER)) { remove(); return; }
            }
            setPos(nx, under.getY() + water.getHeight(level, under), nz);
            ticked++;
        }

        @Override
        public void render(VertexConsumer buffer, Camera camera, float partial) {
            var eye = camera.getPosition();
            float px = (float) (Mth.lerp(partial, xo, x) - eye.x), py = (float) (Mth.lerp(partial, yo, y) - eye.y) + LIFT, pz = (float) (Mth.lerp(partial, zo, z) - eye.z);
            float fade = Mth.clamp(Math.min(age + partial, lifetime - age - partial) / FADE, 0, 1);
            float hx = alongX * FLECK / 2, hz = alongZ * FLECK / 2;
            int light = getLightColor(partial);
            for (int k = 0; k < sprites.length; k++) {
                float cx = px + alongX * flecks[k * 3] - alongZ * flecks[k * 3 + 1], cz = pz + alongZ * flecks[k * 3] + alongX * flecks[k * 3 + 1], alpha = flecks[k * 3 + 2] * fade;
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
}
