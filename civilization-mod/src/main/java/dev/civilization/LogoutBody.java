package dev.civilization;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The body a player leaves behind on logging out where others may hurt them. It takes the place of the lost connection,
 * so the player stays in the world exactly as they were, and its end is the removal the lost connection would have made.
 */
@EventBusSubscriber(modid = "civilization")
public final class LogoutBody extends ServerGamePacketListenerImpl {
    public static final long FRONTIER_MILLIS = 30000L;
    private long until;
    @Nullable private Vec3 pushed;

    private LogoutBody(ServerPlayer player, long until) {
        super(player.server, toNobody(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        this.until = until;
    }
    /** A connection whose far end is nobody. It has a channel of its own because the server asks every player's channel what it can carry. */
    private static Connection toNobody() {
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        return connection;
    }

    /**
     * Asked as a player's connection is lost: true when their body stays behind instead of leaving with them. It stays
     * half a minute outside claims and for as long as the player is marked. Pit fighters, the dead and a player whose
     * account is logging in again leave at once.
     */
    public static boolean stays(ServerPlayer player, DisconnectionDetails lost) {
        if (player.connection instanceof LogoutBody || lost.reason() == PlayerList.DUPLICATE_LOGIN_DISCONNECT_MESSAGE || !player.isAlive()
                || ArenaService.enrolled(ArenaData.get(player.server), player.getUUID()) != null) return false;
        long now = System.currentTimeMillis();
        long until = Math.max(SafeZone.markedUntil(player), CivicAccess.claim(player.level(), player.blockPosition()) == null ? now + FRONTIER_MILLIS : 0);
        if (until <= now) return false;
        new LogoutBody(player, until);
        return true;
    }
    @Nullable public static LogoutBody of(ServerPlayer player) { return player.connection instanceof LogoutBody body ? body : null; }

    /** One tick of a body nobody steers: it falls, is pushed and is hurt like any player, and goes when it dies or its time is up. */
    void pass(long now) {
        if (now >= until || !player.isAlive()) { onDisconnect(new DisconnectionDetails(Component.literal("Left their body"))); return; }
        if (pushed != null) { player.setDeltaMovement(pushed); pushed = null; }
        var from = player.position();
        player.doTick();
        var moved = player.position().subtract(from);
        player.serverLevel().getChunkSource().move(player);
        player.doCheckFallDamage(moved.x, moved.y, moved.z, player.onGround());
    }
    /**
     * Nothing is sent. The one message a body obeys is the push of a blow, which the game leaves to the struck
     * player's own client to carry out.
     */
    @Override public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.getId() == player.getId()) pushed = new Vec3(motion.getXa(), motion.getYa(), motion.getZa());
    }
    /** A kick, the same player logging in again or a stopping server ends the body at its next tick. */
    @Override public void disconnect(DisconnectionDetails details) { until = 0; }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        long now = System.currentTimeMillis();
        for (var player : List.copyOf(event.getServer().getPlayerList().getPlayers())) if (player.connection instanceof LogoutBody body) body.pass(now);
    }
}
