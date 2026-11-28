package dev.civilization.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.civilization.LootBagContent;
import dev.civilization.LootBagEntity;
import dev.civilization.LootBagRules;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** A bag shows its tier: a burlap sack, a leather satchel or a black-steel strongbox. */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LootBagRenderer extends GeoEntityRenderer<LootBagEntity> {
    private static final class Tiers extends GeoModel<LootBagEntity> {
        private static final List<MachineGeoModel<LootBagEntity>> MODELS =
                Stream.of("loot_sack", "loot_satchel", "loot_strongbox").map(MachineGeoModel<LootBagEntity>::new).toList();

        private static MachineGeoModel<LootBagEntity> of(LootBagEntity bag) {
            return MODELS.get(Mth.clamp(bag.tier(), LootBagRules.SACK, LootBagRules.STRONGBOX) - LootBagRules.SACK);
        }
        @Override public ResourceLocation getModelResource(LootBagEntity bag) { return of(bag).getModelResource(bag); }
        @Override public ResourceLocation getTextureResource(LootBagEntity bag) { return of(bag).getTextureResource(bag); }
        @Override public ResourceLocation getAnimationResource(LootBagEntity bag) { return of(bag).getAnimationResource(bag); }
    }

    public LootBagRenderer(EntityRendererProvider.Context context) { super(context, new Tiers()); shadowRadius = .35f; }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LootBagContent.BAG.get(), LootBagRenderer::new);
    }
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
        event.register(LootBagContent.MENU.get(), ContainerScreen::new);
    }
    @Override protected void applyRotations(LootBagEntity bag, PoseStack pose, float age, float ignoredYaw, float partial, float scale) {
        // GeckoLib supplies zero body yaw for an entity that is not living; the bag faces the way its owner faced.
        super.applyRotations(bag, pose, age, bag.getYRot(), partial, scale);
    }
}
