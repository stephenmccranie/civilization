package dev.civilization.mixin;

import dev.civilization.VanillaRetirement;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PotionBrewing.Builder.class)
public abstract class RetiredBrewingMixin {
    /** No brew leads to a retired potion or on from one. */
    @Inject(method = "addMix", at = @At("HEAD"), cancellable = true)
    private void civilization$retiredPotion(Holder<Potion> from, Item reagent, Holder<Potion> to, CallbackInfo ci) {
        if (VanillaRetirement.POTIONS.contains(from) || VanillaRetirement.POTIONS.contains(to)) ci.cancel();
    }
}
