package dev.civilization.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Where no light reaches it is dark. Vanilla lifts every light level a little toward grey, which the brightness
 * setting then stretches until an unlit cave can be walked without a light; that lift is removed. Night vision keeps
 * it, since it brightens what little there is and would have nothing to brighten.
 */
@Mixin(LightTexture.class)
public abstract class LightFloorMixin {
    @ModifyConstant(method = "updateLightTexture", constant = @Constant(floatValue = .04f), require = 2)
    private float civilization$dark(float lift) {
        var player = Minecraft.getInstance().player;
        return player != null && player.hasEffect(MobEffects.NIGHT_VISION) ? lift : 0;
    }
}
