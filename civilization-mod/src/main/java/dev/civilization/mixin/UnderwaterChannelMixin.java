package dev.civilization.mixin;

import com.mojang.blaze3d.audio.Channel;
import dev.civilization.client.Underwater;
import net.minecraft.util.Mth;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A channel playing a sound of the world carries a low-pass filter of its own that follows {@link Underwater#depth}:
 * set as the sound starts, so not even its first instant is clear, and again whenever the depth has changed, on the
 * sound thread's tick of every channel. The filter goes with the channel.
 */
@Mixin(Channel.class)
public abstract class UnderwaterChannelMixin implements Underwater.Channel {
    @Shadow @Final private int source;
    @Unique private boolean civilization$ofTheWorld;
    @Unique private int civilization$filter;
    @Unique private float civilization$depth;

    @Override
    public void civilization$ofTheWorld() {
        civilization$ofTheWorld = true;
        civilization$muffle();
    }

    @Inject(method = "updateStream", at = @At("HEAD"))
    private void civilization$tick(CallbackInfo info) {
        civilization$muffle();
    }

    @Unique
    private void civilization$muffle() {
        float depth = Underwater.depth();
        if (!civilization$ofTheWorld || depth == civilization$depth) return;
        civilization$depth = depth;
        if (civilization$filter == 0) {
            civilization$filter = EXTEfx.alGenFilters();
            EXTEfx.alFilteri(civilization$filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        }
        EXTEfx.alFilterf(civilization$filter, EXTEfx.AL_LOWPASS_GAIN, Mth.lerp(depth, 1, Underwater.KEEPS));
        EXTEfx.alFilterf(civilization$filter, EXTEfx.AL_LOWPASS_GAINHF, Mth.lerp(depth, 1, Underwater.KEEPS_HIGH));
        // A source takes a copy of its filter, so it is given again each time the filter changes
        AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, civilization$filter);
        if (depth == 1) Underwater.muffledOne();
    }

    @Inject(method = "destroy", at = @At("TAIL"))
    private void civilization$free(CallbackInfo info) {
        if (civilization$filter == 0) return;
        EXTEfx.alDeleteFilters(civilization$filter);
        civilization$filter = 0;
    }
}
