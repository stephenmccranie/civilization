package dev.civilization.mixin;

import dev.civilization.LogoutBody;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class LogoutBodyMixin {
    @Shadow public ServerPlayer player;
    @Shadow private void removePlayerFromWorld() {}

    /** A lost connection removes its player from the world unless their body stays; the body's own end comes back through here. */
    @Redirect(method = "onDisconnect", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;removePlayerFromWorld()V"))
    private void civilization$leaveBody(ServerGamePacketListenerImpl connection, DisconnectionDetails lost) {
        if (!LogoutBody.stays(player, lost)) removePlayerFromWorld();
    }
}
