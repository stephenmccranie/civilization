package dev.civilization.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.civilization.LootBagContent;
import dev.civilization.LootBagEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LootBagRenderer extends EntityRenderer<LootBagEntity> {
    // Stand-in looks, one per tier, until the sack, satchel and strongbox models are made.
    private static final Block[] LOOKS = {Blocks.HAY_BLOCK, Blocks.BROWN_WOOL, Blocks.GILDED_BLACKSTONE};

    public LootBagRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius = .3f; }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LootBagContent.BAG.get(), LootBagRenderer::new);
    }
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
        event.register(LootBagContent.MENU.get(), ContainerScreen::new);
    }
    @Override public ResourceLocation getTextureLocation(LootBagEntity bag) { return InventoryMenu.BLOCK_ATLAS; }
    @Override public void render(LootBagEntity bag, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        int tier = Math.clamp(bag.tier(), 1, LOOKS.length);
        float scale = .4f + .08f * tier;
        pose.pushPose();
        pose.scale(scale, scale, scale);
        pose.translate(-.5, 0, -.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(LOOKS[tier - 1].defaultBlockState(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(bag, yaw, partial, pose, buffers, light);
    }
}
