package dev.civilization;

import java.nio.file.Files;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * Two real clients on the open frontier. The peer logs out and its body stays; the host's client sees the body and
 * strikes it; the peer logs back in where the blow threw it; it logs out again and the host kills the body for its
 * bag; the peer comes back to its death screen and respawns; its last logout is left for the server to end by itself.
 */
final class LogoutBodyVisualCheck {
    private static final String ADDRESS = "127.0.0.1:" + PreviewVisualCheck.PEER_PORT, PEER = "Peer";
    private static final double PEER_Z = 1.5;
    private static int ticks, step, waited, peerIn;
    private static volatile int proven = -1;
    private static volatile long bodySeen;
    private static volatile Throwable failure;
    private static boolean connecting, respawned;

    private static void write(Minecraft mc, String name, String value) {
        try { Files.writeString(PreviewVisualCheck.peerFile(mc, name), value); } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static String read(Minecraft mc, String name) { try { return Files.readString(PreviewVisualCheck.peerFile(mc, name)); } catch (Exception e) { return ""; } }
    private static void shot(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "logout-" + name + ".png", mc.getMainRenderTarget(), m -> {}); }
    private static void server(Minecraft mc, Runnable action) { mc.getSingleplayerServer().execute(() -> { try { action.run(); } catch (Throwable t) { failure = t; } }); }
    /** Asks the server every half second until it agrees; the step then moves on. */
    private static void await(Minecraft mc, BooleanSupplier met) {
        int asked = step;
        if (waited % 10 == 0) server(mc, () -> { if (proven < asked && met.getAsBoolean()) proven = asked; });
    }
    private static void next() { step++; waited = 0; }
    private static void tell(Minecraft mc, String order) { write(mc, "step", order); next(); }
    private static ServerPlayer peer(MinecraftServer server) { return server.getPlayerList().getPlayerByName(PEER); }
    /** True once the peer, having left, is a body; a peer that left nothing behind fails the check. */
    private static boolean leftABody(MinecraftServer server, boolean left) {
        if (!left) return false;
        var peer = peer(server);
        if (peer == null) throw new IllegalStateException("The peer logged out on the frontier and left no body");
        return LogoutBody.of(peer) != null;
    }
    private static AbstractClientPlayer seenBody(Minecraft mc) {
        return mc.level.players().stream().filter(p -> p.getGameProfile().getName().equals(PEER)).findFirst()
                .orElseThrow(() -> new IllegalStateException("The host's client does not see the body"));
    }
    private static void strike(Minecraft mc) { mc.gameMode.attack(mc.player, seenBody(mc)); mc.player.swing(InteractionHand.MAIN_HAND); }

    static void tick(Minecraft mc) {
        ticks++; waited++; if (failure != null) throw new IllegalStateException("Logout body check", failure);
        var server = mc.getSingleplayerServer();
        if (ticks == 80) {
            mc.options.hideGui = true; mc.options.fov().set(65); mc.options.pauseOnLostFocus = false; mc.player.getInventory().selected = 0;
            write(mc, "done", ""); write(mc, "step", "join");
            server(mc, () -> {
                var l = server.overworld(); l.setDayTime(6000);
                for (int x = -6; x <= 6; x++) for (int z = -8; z <= 10; z++) {
                    l.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.STONE_BRICKS.defaultBlockState());
                    for (int y = 100; y <= 106; y++) l.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                var host = server.getPlayerList().getPlayers().getFirst();
                host.setGameMode(GameType.SURVIVAL); host.setHealth(host.getMaxHealth()); host.getInventory().clearContent();
                host.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD)); host.teleportTo(l, .5, 100, -.5, Set.of(), 0, 10);
                server.setUsesAuthentication(false); // Disposable local test accounts only.
                if (!server.publishServer(GameType.SURVIVAL, false, PreviewVisualCheck.PEER_PORT)) throw new IllegalStateException("Cannot open the peer test port");
                write(mc, "ready", "ready");
            });
        }
        if (ticks <= 80) return;
        if (ticks > 6000) throw new IllegalStateException("The logout body check stalled at step " + step);
        if (proven == step) { next(); return; }
        boolean done = read(mc, "done").equals(read(mc, "step"));
        switch (step) {
            case 0 -> await(mc, () -> {
                var peer = peer(server); if (peer == null) return false;
                peer.setGameMode(GameType.SURVIVAL); peer.setHealth(peer.getMaxHealth()); peer.getInventory().clearContent();
                peer.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 5)); peer.getInventory().setItem(1, new ItemStack(Items.BREAD));
                peer.teleportTo(server.overworld(), .5, 100, PEER_Z, Set.of(), 180, 0); return true;
            });
            // Long enough for the three seconds in which a new player takes no harm.
            case 1 -> { if (waited >= 100) tell(mc, "leave"); }
            case 2 -> await(mc, () -> leftABody(server, done));
            case 3 -> { if (waited >= 20) { shot(mc, "body"); strike(mc); next(); } }
            case 4 -> { if (waited >= 20) await(mc, () -> {
                var body = peer(server);
                if (body.getHealth() >= body.getMaxHealth()) throw new IllegalStateException("A real sword blow did not hurt the body");
                return true;
            }); }
            case 5 -> tell(mc, "return");
            case 6 -> await(mc, () -> {
                var peer = peer(server); if (!done || peer == null || LogoutBody.of(peer) != null) return false;
                if (peer.getZ() < PEER_Z + .5) throw new IllegalStateException("The peer did not come back where the blow threw its body, but at z " + peer.getZ());
                if (peer.getInventory().countItem(Items.IRON_INGOT) != 5 || !server.overworld().getEntitiesOfClass(LootBagEntity.class, peer.getBoundingBox().inflate(16)).isEmpty())
                    throw new IllegalStateException("A body that lived should come back with its goods and leave no bag");
                peer.teleportTo(server.overworld(), .5, 100, PEER_Z, Set.of(), 180, 0); return true;
            });
            case 7 -> { if (waited >= 100) tell(mc, "leave again"); }
            // Scenery: the body is left weak enough for one blow to kill it.
            case 8 -> await(mc, () -> { if (!leftABody(server, done)) return false; peer(server).setHealth(2); return true; });
            case 9 -> { if (waited >= 20) { strike(mc); next(); } }
            case 10 -> { if (waited >= 40) {
                var bags = mc.level.getEntitiesOfClass(LootBagEntity.class, mc.player.getBoundingBox().inflate(12));
                if (bags.size() != 1) throw new IllegalStateException("The host's client sees " + bags.size() + " bags where the body died");
                if (waited == 40) shot(mc, "bag");
                await(mc, () -> {
                    if (peer(server) != null) throw new IllegalStateException("A killed body should be gone within a tick");
                    var bag = server.overworld().getEntitiesOfClass(LootBagEntity.class, server.getPlayerList().getPlayers().getFirst().getBoundingBox().inflate(12)).getFirst();
                    if (bag.contents().countItem(Items.IRON_INGOT) != 5 || bag.contents().countItem(Items.BREAD) != 1) throw new IllegalStateException("The bag does not hold what the body carried");
                    return true;
                });
            } }
            case 11 -> tell(mc, "return dead");
            // The peer has respawned and quit: its last body is the server's to end.
            case 12 -> await(mc, () -> { if (!leftABody(server, done)) return false; bodySeen = System.currentTimeMillis(); return true; });
            case 13 -> await(mc, () -> {
                if (peer(server) != null) return false;
                long stayed = System.currentTimeMillis() - bodySeen;
                if (stayed < 20000 || stayed > 35000) throw new IllegalStateException("An untouched body should stay about half a minute, not " + stayed + " ms");
                return true;
            });
            default -> { com.mojang.logging.LogUtils.getLogger().info("LOGOUT BODY VERIFIED"); mc.stop(); }
        }
    }

    static void peer(Minecraft mc) {
        if (mc.screen instanceof DisconnectedScreen) throw new IllegalStateException("The server refused or dropped the peer");
        String told = read(mc, "step"); boolean here = mc.level != null && mc.player != null;
        peerIn = here ? peerIn + 1 : 0;
        if (told.isEmpty() || told.equals(read(mc, "done"))) return;
        if (told.startsWith("leave")) {
            if (here && peerIn >= 20) { mc.level.disconnect(); mc.disconnect(); mc.setScreen(new TitleScreen()); connecting = false; write(mc, "done", told); }
            return;
        }
        if (!here) {
            if (!connecting && mc.screen instanceof TitleScreen) { connecting = true; ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(ADDRESS), new ServerData("Logout test", ADDRESS, ServerData.Type.OTHER), false, null); }
            return;
        }
        mc.options.pauseOnLostFocus = false; mc.options.hideGui = true;
        if (peerIn < 60) return;
        if (told.equals("return")) {
            if (mc.player.getInventory().countItem(Items.IRON_INGOT) != 5) throw new IllegalStateException("The returning peer's client does not hold its goods");
            shot(mc, "peer-back"); write(mc, "done", told);
        }
        if (told.equals("return dead")) {
            if (mc.screen instanceof DeathScreen) { if (!respawned) { shot(mc, "peer-dead"); mc.player.respawn(); respawned = true; } return; }
            if (!respawned) throw new IllegalStateException("The owner of a killed body should come back to the death screen");
            if (!mc.player.isAlive() || !mc.player.getInventory().isEmpty()) return;
            write(mc, "done", told); mc.stop();
        }
    }
}
