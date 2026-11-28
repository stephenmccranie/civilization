package dev.civilization.mixin.compat;

import dev.civilization.CloudCover;
import dev.civilization.client.Land;
import dev.civilization.client.LocalWeather;
import dev.civilization.client.PhotonRivers;
import dev.civilization.client.PhotonSky;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every Iris program that draws the shared sky or river water gets those uniforms with its own. Iris keeps one of
 * these per program and updates it while the program is bound, whatever kind of program it is: Photon's prepare and
 * deferred passes, Sodium's terrain and water, entities and Distant Horizons.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.gl.program.ProgramUniforms", remap = false)
public abstract class IrisPhotonUniformMixin {
    @Unique private static final float[] civilization$clear = new float[9];
    @Unique private static final float civilization$mild = 18;
    @Unique private static final String[] civilization$names = {"civilizationCloudShift", "civilizationCloudGrid",
            "civilizationCloudiness", "civilizationWeather", "civilizationLand", "civilizationCave", "civilizationDamp",
            "civilizationRiverCount", "civilizationRiverLine", "civilizationRiverAlong"};
    // Each name's location in this program, -1 where it lacks one; found on the first update, with the program bound.
    @Unique private int[] civilization$uniforms;

    @Inject(method = "update()V", at = @At("TAIL"), require = 1)
    private void civilization$uniforms(CallbackInfo ci) {
        int[] at = civilization$uniforms;
        if (at == null) {
            int id = GL20C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
            at = civilization$uniforms = new int[civilization$names.length];
            for (int k = 0; k < at.length; k++) at[k] = GL20C.glGetUniformLocation(id, civilization$names[k]);
        }
        if (at[0] >= 0 || at[1] >= 0 || at[2] >= 0 || at[3] >= 0 || at[4] >= 0 || at[5] >= 0 || at[6] >= 0) civilization$sky(at);
        if (at[7] >= 0 || at[8] >= 0 || at[9] >= 0) PhotonRivers.upload(at[7], at[8], at[9]);
    }

    @Unique
    private static void civilization$sky(int[] at) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        var snapshot = LocalWeather.snapshot(mc.level);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double clock = LocalWeather.clock(mc.level, partial);
        // Before the first snapshot the camera sits in a clear, mild centre district.
        double cornerX = snapshot == null ? camera.x - 1.5 * CloudCover.DISTRICT : (snapshot.x() - 1) * (double) CloudCover.DISTRICT;
        double cornerZ = snapshot == null ? camera.z - 1.5 * CloudCover.DISTRICT : (snapshot.z() - 1) * (double) CloudCover.DISTRICT;
        if (at[0] >= 0) GL20C.glUniform2f(at[0], CloudCover.shift(camera.x, CloudCover.WIND_X, clock), CloudCover.shift(camera.z, CloudCover.WIND_Z, clock));
        if (at[1] >= 0) GL20C.glUniform2f(at[1], (float) (camera.x - cornerX), (float) (camera.z - cornerZ));
        float[] cloudiness = snapshot == null ? civilization$clear : snapshot.cloudiness();
        if (at[2] >= 0) GL20C.glUniform1fv(at[2], cloudiness);
        if (at[3] >= 0) GL20C.glUniform3fv(at[3], PhotonSky.weather(snapshot == null ? civilization$mild : snapshot.air(),
                CloudCover.cloudiness(cloudiness, (float) (camera.x - cornerX), (float) (camera.z - cornerZ)), mc.level.getRainLevel(partial)));
        if (at[4] >= 0) GL20C.glUniform1f(at[4], Land.level(partial));
        if (at[5] >= 0) GL20C.glUniform1f(at[5], Land.underground(partial));
        if (at[6] >= 0) GL20C.glUniform2f(at[6], Land.damp(partial), Land.light(partial));
    }
}
