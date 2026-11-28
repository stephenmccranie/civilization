package dev.civilization.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How open water is heard. A river, a fall or a hull's waterline is water spread about the listener, not a point, so
 * its voice sits just over the listener's head and leans toward where the water lies, further the further off that
 * is and never wholly to one side; how far off it is tells in its level alone. Each of the sounds of water is a
 * {@link Loop} kept up through {@link #heard}.
 */
final class WaterVoice {
    private WaterVoice() {}
    /** The most a voice leans to the side its water lies, in blocks beside the block it sits overhead, and the blocks away at which it leans half of that. */
    private static final double LEAN = .8, SPREAD = 12;

    /** A sound of this mod's that only the client knows: nothing registers or sends it. */
    static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("civilization", name));
    }

    /** The share of its strength a sound of water keeps this far off, when it is gone at {@code carries} blocks. */
    static float carried(double away, double carries) {
        return (float) Mth.square(Mth.clamp(1 - away / carries, 0, 1));
    }

    /** Keeps one voice up for this tick at this level and pitch, heard from {@code ear} with its water lying at {@code water}. */
    static Loop heard(Loop loop, SoundEvent sound, float level, float pitch, Vec3 ear, Vec3 water) {
        double acrossX = water.x - ear.x, acrossZ = water.z - ear.z;
        double lean = LEAN / (Math.sqrt(acrossX * acrossX + acrossZ * acrossZ) + SPREAD);
        return Loop.sustain(loop, sound, SoundSource.AMBIENT, level, pitch, new Vec3(ear.x + acrossX * lean, ear.y + 1, ear.z + acrossZ * lean));
    }
}
