package dev.civilization;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class HearthPayload {
    /** What one player sees at the hearth: the header everyone sees, the whitelist only its owner receives, what this
     *  player may do (the {@link HearthMenu} flags), the reserve, and the last action's result. */
    public record State(int menuId, List<String> header, List<String> whitelist, int flags, int coal, String notice) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(ResourceLocation.parse("civilization:hearth_state"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Access(int menuId, String username, boolean remove) implements CustomPacketPayload {
        public static final Type<Access> TYPE = new Type<>(ResourceLocation.parse("civilization:hearth_access"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static List<String> lines(RegistryFriendlyByteBuf b, int most, int length) {
        int size = b.readVarInt(); if (size < 0 || size > most) throw new IllegalArgumentException("Invalid list length");
        var lines = new ArrayList<String>(); for (int i = 0; i < size; i++) lines.add(b.readUtf(length));
        return List.copyOf(lines);
    }
    private static void lines(RegistryFriendlyByteBuf b, List<String> lines, int length) { b.writeVarInt(lines.size()); lines.forEach(line -> b.writeUtf(line, length)); }
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(State.TYPE, new StreamCodec<RegistryFriendlyByteBuf, State>() {
            @Override public State decode(RegistryFriendlyByteBuf b) {
                return new State(b.readVarInt(), lines(b, 8, 128), lines(b, 1024, 64), b.readVarInt(), b.readVarInt(), b.readUtf(256));
            }
            @Override public void encode(RegistryFriendlyByteBuf b, State s) {
                b.writeVarInt(s.menuId); lines(b, s.header, 128); lines(b, s.whitelist, 64); b.writeVarInt(s.flags); b.writeVarInt(s.coal); b.writeUtf(s.notice, 256);
            }
        }, (state, context) -> { if (context.player().containerMenu instanceof HearthMenu menu && menu.containerId == state.menuId) menu.state = state; });
        registrar.playToServer(Access.TYPE, new StreamCodec<RegistryFriendlyByteBuf, Access>() {
            @Override public Access decode(RegistryFriendlyByteBuf b) { return new Access(b.readVarInt(), b.readUtf(16), b.readBoolean()); }
            @Override public void encode(RegistryFriendlyByteBuf b, Access a) { b.writeVarInt(a.menuId); b.writeUtf(a.username, 16); b.writeBoolean(a.remove); }
        }, (access, context) -> { if (context.player().containerMenu instanceof HearthMenu menu && menu.containerId == access.menuId) menu.whitelist(access.username, access.remove); });
    }
}
