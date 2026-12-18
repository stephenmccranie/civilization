package dev.civilization.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.civilization.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * {@link CoalHeap}s as Minecraft draws them, in the lump sheet: ground piles with the terrain, each laid against its
 * neighbours so adjacent piles and the walls they lie against make one heap; the load on a Coal Loading Shovel, heaped
 * by how much it carries; and a falling chunk. The Hearth's stores are drawn by {@link MachineBlockModel}.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CoalHeapModel {
    private static TextureAtlasSprite sheet;
    private CoalHeapModel() {}

    @SubscribeEvent static void bake(ModelEvent.ModifyBakingResult event) {
        sheet = event.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS, ResourceLocation.fromNamespaceAndPath("civilization", "block/coal_lumps")));
        CHUNKS.clear();
        for (var state : CoalMiningContent.PILE.get().getStateDefinition().getPossibleStates())
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (key, original) -> new Pile(original));
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(ResourceLocation.fromNamespaceAndPath("civilization", "coal_loading_shovel")), (key, original) -> new Shovel(original));
    }

    /** A heap face as a block quad, darkened where it sinks between lumps. */
    static BakedQuad bake(CoalHeap.Face face) {
        var builder = new QuadBakingVertexConsumer();
        var n = face.normal();
        builder.setSprite(sheet); builder.setDirection(Direction.getNearest(n.x(), n.y(), n.z())); builder.setShade(true); builder.setHasAmbientOcclusion(false);
        for (int i = 0; i < 4; i++) {
            var p = face.corners()[i]; int shade = Math.round(255 * face.shade()[i]);
            builder.addVertex(p.x(), p.y(), p.z()).setColor(shade, shade, shade, 255).setUv(sheet.getU(face.uv()[2 * i]), sheet.getV(face.uv()[2 * i + 1])).setUv2(0, 0).setNormal(n.x(), n.y(), n.z());
        }
        return builder.bakeQuad();
    }
    private static List<BakedQuad> bake(List<CoalHeap.Face> faces) { return faces.stream().map(CoalHeapModel::bake).toList(); }

    /** A ground pile, laid against the piles and walls around it on its own level. */
    static final class Pile extends BakedModelWrapper<BakedModel> {
        private static final ModelProperty<Long> AROUND = new ModelProperty<>();
        /** The eight neighbours, the four sides first. */
        private static final int[][] NEAR = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
        private static final int OPEN = 0, WALL = 15;
        private final Map<Long, List<BakedQuad>> cache = Collections.synchronizedMap(new LinkedHashMap<>(128, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, List<BakedQuad>> e) { return size() > 512; }
        });
        Pile(BakedModel original) { super(original); }

        /** The pile's level, each neighbour's (a pile's level, open or wall) and one of four layouts by position. */
        @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            long key = RawCoalPileBlock.level(state.getValue(RawCoalPileBlock.UNITS));
            for (int i = 0; i < NEAR.length; i++) {
                var at = pos.offset(NEAR[i][0], 0, NEAR[i][1]); var near = level.getBlockState(at);
                int code = near.is(CoalMiningContent.PILE.get()) ? RawCoalPileBlock.level(near.getValue(RawCoalPileBlock.UNITS)) : i < 4 && near.isCollisionShapeFullBlock(level, at) ? WALL : OPEN;
                key |= (long)code << (4 + 4 * i);
            }
            key |= (long)(Math.floorMod(pos.getX() * 31 + pos.getZ() * 17, 4)) << 36;
            return data.derive().with(AROUND, key).build();
        }
        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) { return getQuads(state, side, rand, ModelData.EMPTY, null); }
        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, net.minecraft.client.renderer.RenderType type) {
            if (side != null || state == null) return List.of();
            Long key = data.get(AROUND);
            long around = key != null ? key : RawCoalPileBlock.level(state.getValue(RawCoalPileBlock.UNITS));
            return cache.computeIfAbsent(around, Pile::lay);
        }
        /** Its own mound reaches the sides where a pile or a wall stands and peaks at the middle elsewhere, crowned
         *  higher the more piles surround it, so a heap of many piles rises to its middle; each neighbouring pile's
         *  mound reaches to the shared edge. */
        private static List<BakedQuad> lay(long key) {
            int own = (int)(key & 15);
            int[] near = new int[8];
            for (int i = 0; i < 8; i++) near[i] = (int)(key >> (4 + 4 * i) & 15);
            boolean n = near[0] != OPEN, e = near[1] != OPEN, s = near[2] != OPEN, w = near[3] != OPEN;
            var mounds = new ArrayList<CoalHeap.Mound>();
            mounds.add(new CoalHeap.Mound(w ? 0 : 8, n ? 0 : 8, e ? 16 : 8, s ? 16 : 8, CoalHeap.PILE[own]));
            int piles = 0; for (int code : near) if (code != OPEN && code != WALL) piles++;
            mounds.add(new CoalHeap.Mound(8, 8, 8, 8, CoalHeap.PILE[own] + .5f * piles));
            for (int i = 0; i < 8; i++) {
                if (near[i] == OPEN || near[i] == WALL) continue;
                int dx = NEAR[i][0], dz = NEAR[i][1];
                float cx = 8 + 16 * dx, cz = 8 + 16 * dz;
                float x0 = dx > 0 && dz == 0 ? 16 : cx, x1 = dx < 0 && dz == 0 ? 0 : cx, z0 = dz > 0 && dx == 0 ? 16 : cz, z1 = dz < 0 && dx == 0 ? 0 : cz;
                mounds.add(new CoalHeap.Mound(Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1), CoalHeap.PILE[near[i]]));
            }
            return bake(CoalHeap.lay(mounds, 0, 0, 16, 16, 0, true, key));
        }
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public TriState useAmbientOcclusion(BlockState state, ModelData data, net.minecraft.client.renderer.RenderType type) { return TriState.FALSE; }
    }

    /** The shovel with its load heaped on the blade's face, by how many of its sixteen raw units it carries. */
    static final class Shovel extends BakedModelWrapper<BakedModel> {
        /** The blade's face in the item model: x across, y along the blade, its load lying on +z. */
        private static final float LEFT = 4, RIGHT = 12, HEEL = 16.5f, TIP = 21.5f, FACE = 7.5f;
        private final Map<Integer, BakedModel> loaded = new ConcurrentHashMap<>();
        private final ItemOverrides overrides = new ItemOverrides() {
            @Override public BakedModel resolve(BakedModel model, ItemStack stack, ClientLevel level, LivingEntity entity, int seed) {
                int load = CoalMiningContent.load(stack);
                return load == 0 ? Shovel.this : loaded.computeIfAbsent(load, Shovel.this::load);
            }
        };
        Shovel(BakedModel original) { super(original); }
        @Override public ItemOverrides getOverrides() { return overrides; }

        private BakedModel load(int units) {
            // The heap lies in its own frame, x and z over the ground and y up; turned a quarter about x, its ground is
            // the blade's face and its up the face's outward normal.
            // Its flanks run down to the blade's edges, so a full load stands as a ridge along the blade.
            float height = 1.5f + 3.5f * units / CoalShovelItem.CAPACITY, inset = (height - .5f) / CoalHeap.SLOPE;
            float midX = (LEFT + RIGHT) / 2, midZ = -(HEEL + TIP) / 2;
            var mound = new CoalHeap.Mound(Math.min(LEFT + inset, midX), Math.min(-TIP + inset, midZ), Math.max(RIGHT - inset, midX), Math.max(-HEEL - inset, midZ), height);
            var faces = CoalHeap.lay(List.of(mound), LEFT, -TIP, RIGHT, -HEEL, 0, true, units);
            var turn = new Matrix3f().rotationX((float)Math.PI / 2);
            var quads = new ArrayList<>(originalModel.getQuads(null, null, RandomSource.create()));
            for (var face : faces) {
                var corners = new Vector3f[4];
                for (int i = 0; i < 4; i++) corners[i] = turn.transform(new Vector3f(face.corners()[i])).add(0, 0, FACE / 16);
                quads.add(bake(new CoalHeap.Face(corners, face.uv(), turn.transform(new Vector3f(face.normal())), face.shade())));
            }
            var all = List.copyOf(quads);
            return new BakedModelWrapper<>(originalModel) {
                @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand) { return side == null ? all : List.of(); }
                @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, net.minecraft.client.renderer.RenderType type) { return getQuads(state, side, rand); }
                // A wrapper's display transform and render passes give back the original, which the item renderer would
                // then draw without the load.
                @Override public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, PoseStack pose, boolean leftHand) { originalModel.applyTransform(context, pose, leftHand); return this; }
                @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return List.of(this); }
            };
        }
    }

    /** A falling chunk: a clump of lumps by how many raw units it carries, centred on the entity. */
    private static final Map<Integer, List<BakedQuad>> CHUNKS = new ConcurrentHashMap<>();
    static void chunk(int units, PoseStack pose, VertexConsumer out, int light) {
        int level = RawCoalPileBlock.level(units);
        var quads = CHUNKS.computeIfAbsent(level, l -> {
            float h = 1.5f + .5f * l, r = 1 + .4f * l;
            return bake(CoalHeap.lay(List.of(new CoalHeap.Mound(-.5f, -.5f, .5f, .5f, h)), -r - 1, -r - 1, r + 1, r + 1, 0, true, l));
        });
        float[] bright = {1, 1, 1, 1}; int[] lights = {light, light, light, light};
        for (var quad : quads) out.putBulkData(pose.last(), quad, bright, 1, 1, 1, 1, lights, OverlayTexture.NO_OVERLAY, true);
    }
}
