package dev.civilization;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Safety is a place: a player counts as on the frontier outside protecting claims, and everywhere while marked. */
@EventBusSubscriber(modid = "civilization")
public final class SafeZone {
    public static final long MARK_MILLIS = 5 * 60000L, WOUND_MILLIS = 30000L;
    private static final String MARKED_UNTIL = "civilization_marked_until", WOUNDED_UNTIL = "civilization_wounded_until";
    private enum Standing {
        SAFE("Safe zone"), FRONTIER("Frontier"), MARKED("Marked for 5 minutes: claims will not protect you");
        final String text;
        Standing(String text) { this.text = text; }
    }
    private static final Map<UUID, Standing> SHOWN = new HashMap<>();

    public static long markedUntil(Player player) { return player.getPersistentData().getLong(MARKED_UNTIL); }
    public static boolean marked(Player player, long now) { return now < markedUntil(player); }
    public static void mark(Player player, long now) { player.getPersistentData().putLong(MARKED_UNTIL, now + MARK_MILLIS); }
    /** True while a wound from another player is fresh; natural healing waits for it. */
    public static boolean wounded(Player player, long now) { return now < player.getPersistentData().getLong(WOUNDED_UNTIL); }
    public static boolean frontier(Player player, long now) {
        return marked(player, now) || CivicAccess.claim(player.level(), player.blockPosition()) == null;
    }
    /** The one rule for harm between players: opponents in a live pit match, a marked victim, or both on the frontier. */
    public static boolean mayHurt(Player attacker, Player victim) {
        if (attacker == victim || !(victim.level() instanceof ServerLevel level)) return true;
        if (ArenaService.opposed(ArenaData.get(level.getServer()), attacker, victim)) return true;
        long now = System.currentTimeMillis();
        return marked(victim, now) || frontier(attacker, now) && frontier(victim, now);
    }
    public static void refuse(Player attacker) {
        attacker.displayClientMessage(Component.literal(frontier(attacker, System.currentTimeMillis())
                ? "They are in a safe zone." : "You are in a safe zone."), true);
    }
    @SubscribeEvent public static void hurt(LivingDamageEvent.Post e) {
        if (e.getNewDamage() <= 0 || !(e.getEntity() instanceof ServerPlayer victim) || !(e.getSource().getEntity() instanceof ServerPlayer attacker)
                || attacker == victim || ArenaService.opposed(ArenaData.get(victim.server), attacker, victim)) return;
        long now = System.currentTimeMillis();
        mark(attacker, now);
        victim.getPersistentData().putLong(WOUNDED_UNTIL, now + WOUND_MILLIS);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 0) return;
        long now = System.currentTimeMillis();
        for (var player : e.getServer().getPlayerList().getPlayers()) {
            var standing = marked(player, now) ? Standing.MARKED : frontier(player, now) ? Standing.FRONTIER : Standing.SAFE;
            if (SHOWN.put(player.getUUID(), standing) != standing) player.displayClientMessage(Component.literal(standing.text), true);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { SHOWN.remove(e.getEntity().getUUID()); }
    private SafeZone() {}
}
