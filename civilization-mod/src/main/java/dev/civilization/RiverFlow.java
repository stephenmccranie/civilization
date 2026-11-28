package dev.civilization;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.LoggerFactory;

/**
 * The lines rivers run along. On a Terrain Diffusion world whatever follows the rivers holds the lines within
 * {@link #REACH} blocks of it: a player, whose client draws the water flowing downstream, and a vessel, which the
 * water carries ({@link RiverCurrent}). The lines are read off the server thread, since a river region may still be
 * building.
 */
@EventBusSubscriber(modid = "civilization")
public final class RiverFlow {
    private RiverFlow() {}
    /** Floats per point of a line: block x, block z, blocks of river above the point, half-width in blocks. */
    public static final int POINT = 4;
    private static final int REACH = 192, MOVE = 64;
    // Most points a payload may carry
    private static final int MAX_POINTS = 16384;
    private static final Map<UUID, Near> PLAYERS = new ConcurrentHashMap<>();
    private static final ExecutorService FETCH = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "Civilization rivers");
        thread.setDaemon(true);
        return thread;
    });

    /** The river lines around something that moves; none until the first have been read. */
    static final class Near {
        private record Centre(ServerLevel level, int x, int z) {}
        // Where the newest lines were asked for
        private volatile Centre centre;
        volatile float[][] lines = {};

        /**
         * Reads the lines again once (x, z) is {@link #MOVE} blocks from where they were last read, and hands them to
         * {@code arrived} on the server thread. Until they arrive the earlier lines stand.
         */
        void follow(ServerLevel level, int x, int z, Consumer<float[][]> arrived) {
            var last = centre;
            if (!TerrainDiffusion.supported(level.getChunkSource().getGenerator().getBiomeSource())
                    || last != null && last.level == level && (long) (x - last.x) * (x - last.x) + (long) (z - last.z) * (z - last.z) < MOVE * MOVE) return;
            var asked = new Centre(level, x, z);
            centre = asked;
            var server = level.getServer();
            FETCH.execute(() -> {
                if (centre != asked) return;
                float[][] read;
                try {
                    read = TerrainDiffusion.riverLines(x, z, REACH);
                } catch (RuntimeException ex) {
                    LoggerFactory.getLogger(RiverFlow.class).error("River lines unavailable around {}, {}; that water stays still", x, z, ex);
                    return;
                }
                server.execute(() -> {
                    if (centre != asked) return;
                    lines = read;
                    arrived.accept(read);
                });
            });
        }
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) return;
        var server = level.getServer();
        for (var player : level.players()) {
            UUID id = player.getUUID();
            var near = PLAYERS.computeIfAbsent(id, k -> new Near());
            near.follow(level, player.getBlockX(), player.getBlockZ(), lines -> {
                var to = server.getPlayerList().getPlayer(id);
                if (to != null && PLAYERS.get(id) == near) PacketDistributor.sendToPlayer(to, new Lines(lines));
            });
        }
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) { PLAYERS.remove(event.getEntity().getUUID()); }

    @SubscribeEvent
    public static void travelled(PlayerEvent.PlayerChangedDimensionEvent event) { PLAYERS.remove(event.getEntity().getUUID()); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { PLAYERS.clear(); }

    /** The river lines around a player, replacing those they had. */
    public record Lines(float[][] lines) implements CustomPacketPayload {
        public static final Type<Lines> TYPE = new Type<>(ResourceLocation.parse("civilization:river_lines"));
        public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, new StreamCodec<RegistryFriendlyByteBuf, Lines>() {
                public Lines decode(RegistryFriendlyByteBuf buf) {
                    float[][] lines = new float[buf.readVarInt()][];
                    int points = 0;
                    for (int k = 0; k < lines.length; k++) {
                        int n = buf.readVarInt();
                        points += n;
                        if (n < 2 || points > MAX_POINTS) throw new IllegalArgumentException("River line points");
                        float[] line = lines[k] = new float[n * POINT];
                        for (int f = 0; f < line.length; f++) {
                            line[f] = buf.readFloat();
                            if (!Float.isFinite(line[f])) throw new IllegalArgumentException("River line value");
                        }
                    }
                    return new Lines(lines);
                }

                public void encode(RegistryFriendlyByteBuf buf, Lines payload) {
                    buf.writeVarInt(payload.lines.length);
                    for (float[] line : payload.lines) {
                        buf.writeVarInt(line.length / POINT);
                        for (float f : line) buf.writeFloat(f);
                    }
                }
            }, (payload, context) -> dev.civilization.client.PhotonRivers.accept(context.player().level(), payload.lines));
        }
    }
}
