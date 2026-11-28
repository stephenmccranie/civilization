package dev.civilization.client;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How open water is heard. A river, a fall or a hull's waterline is water spread about the listener, not a point, so
 * its voice comes from over the listener's head, leaning toward where the water lies, further the further off that
 * is and never wholly to one side; how far off the water is tells in its level alone. The voice itself is set far
 * out along that line and does not fade with distance, so the listener's own movement between one tick and the next
 * cannot swing it round them. Each of the sounds of water is a {@link Loop} kept up through {@link #heard}.
 * A voice is ambience and named as the game names its own, {@code ambient.}: its place is not where its water is, so
 * anything that works out how a sound reaches the listener from where it is played must leave it alone, and
 * Sound Physics Remastered leaves ambience alone.
 */
final class WaterVoice {
    private WaterVoice() {}
    /** The most a voice leans to the side its water lies, in blocks beside each block it stands overhead, and the blocks away at which it leans half of that. */
    private static final double LEAN = .8, SPREAD = 12;
    /** Blocks overhead a voice is set. */
    private static final double FAR = 32;

    /** A voice of this mod's that only the client knows: nothing registers or sends it. */
    static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("civilization", "ambient." + name));
    }

    /** The share of its strength a sound of water keeps this far off, when it is gone at {@code carries} blocks. */
    static float carried(double away, double carries) {
        return (float) Mth.square(Mth.clamp(1 - away / carries, 0, 1));
    }

    /** Keeps one voice up for this tick at this level and pitch, heard from {@code ear} with its water lying at {@code water}. */
    static Loop heard(Loop loop, SoundEvent sound, float level, float pitch, Vec3 ear, Vec3 water) {
        double acrossX = water.x - ear.x, acrossZ = water.z - ear.z;
        double lean = FAR * LEAN / (Math.sqrt(acrossX * acrossX + acrossZ * acrossZ) + SPREAD);
        return Loop.sustain(loop, sound, SoundSource.AMBIENT, SoundInstance.Attenuation.NONE, level, pitch, new Vec3(ear.x + acrossX * lean, ear.y + FAR, ear.z + acrossZ * lean));
    }
}
