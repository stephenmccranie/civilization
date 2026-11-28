package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;

/**
 * With the camera under water the world is heard through it: every sound of the world loses its brightness and some
 * of its strength, closing in over a quarter of a second as the head goes under and opening as it comes up. Music and
 * the interface are not of the world and stay clear. Each sound's own channel carries the filter
 * ({@code UnderwaterChannelMixin}), which follows {@link #depth}.
 */
@EventBusSubscriber(modid = "civilization", value = Dist.CLIENT)
public final class Underwater {
    private Underwater() {}
    /** What is left of a sound of the world heard from under water: of all of it, and of its high part. */
    public static final float KEEPS = .7f, KEEPS_HIGH = .04f;
    /** The share of the way under or out the hearing goes each tick. */
    private static final float CLOSES = .2f;
    private static volatile float depth;
    private static volatile int muffled;

    /** A sound channel that can be heard through water. */
    public interface Channel {
        /** Marks the channel's sound as one of the world, heard through the water from now on. */
        void civilization$ofTheWorld();
    }

    /** How far under the hearing is: 0 in the air, 1 under water. */
    public static float depth() { return depth; }

    /** Times a channel has been set to be heard wholly through water since the client started. */
    public static int muffled() { return muffled; }

    /** Counts one more; the sound thread's alone to call. */
    public static void muffledOne() { muffled++; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        boolean under = mc.level != null && mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER;
        depth = Mth.approach(depth, under ? 1 : 0, CLOSES);
    }

    @SubscribeEvent
    public static void started(PlaySoundSourceEvent event) { started(event.getSound(), event.getChannel()); }

    @SubscribeEvent
    public static void started(PlayStreamingSourceEvent event) { started(event.getSound(), event.getChannel()); }

    private static void started(SoundInstance sound, com.mojang.blaze3d.audio.Channel channel) {
        if (sound.getSource() != SoundSource.MUSIC && sound.getSource() != SoundSource.MASTER) ((Channel) channel).civilization$ofTheWorld();
    }
}
