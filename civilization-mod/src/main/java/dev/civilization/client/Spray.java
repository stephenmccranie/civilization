package dev.civilization.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Water thrown into the air where it falls ({@link WhiteWater}). A drop is coarse: small, bright and heavy, it arcs
 * up and out and falls back to the water. Mist is fine: a pale billow that climbs, slows, spreads and thins away,
 * and is what shows a fall from far off. The client's own: nothing is sent or saved.
 */
final class Spray extends SingleQuadParticle {
    /** Four billows in a 2x2 sheet, drawn by {@code tools/mist_texture.py}: pixel for pixel a 32-pixel block's when two blocks across. */
    private static final ResourceLocation BILLOWS = ResourceLocation.fromNamespaceAndPath("civilization", "textures/particle/mist.png");
    /** Mist is drawn from its own sheet and writes no depth, so one billow never cuts a hole in another or in the foam behind it. */
    private static final ParticleRenderType MIST = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, BILLOWS);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() { return "civilization:mist"; }
    };

    private final ParticleRenderType sheet;
    private final float u0, v0, u1, v1;
    // Blocks its size gains each tick, its opacity at its most, the ticks it takes to appear, and the height it ends at
    private final float spreads, full;
    private final int appears;
    private final double floor;

    /** Throws a drop from (x, y, z) on the water at (moveX, moveY, moveZ) blocks a tick; it is gone when it falls back. */
    static void drop(ClientLevel level, double x, double y, double z, double moveX, double moveY, double moveZ) {
        var random = level.random;
        var sprite = ((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES)).getSprite(ResourceLocation.withDefaultNamespace("generic_" + random.nextInt(4)));
        Minecraft.getInstance().particleEngine.add(new Spray(level, x, y, z, moveX, moveY, moveZ, ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT,
                sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), .04f + random.nextFloat() * .05f, 0, .85f, 0, 60, 1, .98f, y - .1));
    }

    /** Raises a billow of mist {@code size} blocks across from (x, y, z), setting off at (moveX, moveY, moveZ) blocks a tick and slowing to a third of that as it spreads and thins. */
    static void mist(ClientLevel level, double x, double y, double z, double moveX, double moveY, double moveZ, float size) {
        var random = level.random;
        int life = 100 + random.nextInt(60);
        // One of the four billows
        float u = random.nextInt(2) * .5f, v = random.nextInt(2) * .5f;
        Minecraft.getInstance().particleEngine.add(new Spray(level, x, y, z, moveX, moveY, moveZ, MIST,
                u, v, u + .5f, v + .5f, size / 2, size * .2f / life, .26f + random.nextFloat() * .1f, 6, life, 0, .99f, Double.NEGATIVE_INFINITY));
    }

    private Spray(ClientLevel level, double x, double y, double z, double moveX, double moveY, double moveZ, ParticleRenderType sheet,
                  float u0, float v0, float u1, float v1, float size, float spreads, float full, int appears, int life, float gravity, float friction, double floor) {
        super(level, x, y, z);
        xd = moveX;
        yd = moveY;
        zd = moveZ;
        this.sheet = sheet;
        this.u0 = u0;
        this.v0 = v0;
        this.u1 = u1;
        this.v1 = v1;
        this.spreads = spreads;
        this.full = full;
        this.appears = appears;
        this.floor = floor;
        this.gravity = gravity;
        this.friction = friction;
        quadSize = size;
        lifetime = life;
        hasPhysics = false;
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        alpha = appears == 0 ? full : 0;
        setColor(.95f, .97f, 1);
    }

    @Override
    public void tick() {
        super.tick();
        quadSize += spreads;
        alpha = full * Mth.clamp((age + 1f) / (appears + 1), 0, 1) * Mth.clamp(1 - (float) age / lifetime, 0, 1);
        if (y < floor) remove();
    }

    @Override protected float getU0() { return u0; }
    @Override protected float getU1() { return u1; }
    @Override protected float getV0() { return v0; }
    @Override protected float getV1() { return v1; }

    @Override
    public ParticleRenderType getRenderType() { return sheet; }
}
