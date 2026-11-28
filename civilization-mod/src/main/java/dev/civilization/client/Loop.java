package dev.civilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * A steady sound that lasts as long as something keeps it up. Whatever makes the sound calls {@link #sustain} every
 * tick with the level, pitch and place it should have now; the loop eases toward that level over about a second, and
 * ends once it has fallen silent or a tick passes without the call, as when its source is broken, unloaded or left
 * behind in another world.
 */
final class Loop extends AbstractTickableSoundInstance {
    private float target;
    private boolean sustained = true;

    private Loop(SoundEvent sound, SoundSource source, Attenuation attenuation) {
        super(sound, source, RandomSource.create());
        this.attenuation = attenuation;
        looping = true;
        delay = 0;
        volume = 0;
    }

    /**
     * Keeps a loop of this sound up for this tick, starting one when none is sounding and it is wanted: fading with
     * its distance from the listener as the game fades sounds, or, with no attenuation, heard at its level from
     * wherever it is. Returns the loop to hand back next tick: null while there is none.
     */
    static Loop sustain(Loop loop, SoundEvent sound, SoundSource source, Attenuation attenuation, float level, float pitch, Vec3 at) {
        var sounds = Minecraft.getInstance().getSoundManager();
        boolean sounding = loop != null && sounds.isActive(loop);
        if (!sounding) {
            // Nothing is started that the player's own volume for all sounds, or for this kind, would not let play
            var options = Minecraft.getInstance().options;
            if (level == 0 || options.getSoundSourceVolume(SoundSource.MASTER) == 0 || options.getSoundSourceVolume(source) == 0) return null;
            loop = new Loop(sound, source, attenuation);
        }
        loop.target = level;
        loop.pitch = pitch;
        loop.x = at.x;
        loop.y = at.y;
        loop.z = at.z;
        loop.sustained = true;
        if (!sounding) sounds.play(loop);
        return loop;
    }

    @Override public boolean canStartSilent() { return true; }

    @Override public void tick() {
        if (!sustained) { stop(); return; }
        sustained = false;
        volume += (target - volume) * .05f;
        if (target == 0 && volume < .01f) stop();
    }
}
