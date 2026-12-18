package dev.civilization;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public final class LogoutBodyGameTests {
    private static final long SECOND = 1000L;

    /**
     * A player in the world on the game's own connection handler over a socket that was never opened and so sends
     * nothing, standing on a block in the test's space and past the three seconds in which a new player takes no harm.
     * Every test sees its players out of the world again within the tick, so none of them loads chunks.
     */
    private static ServerPlayer player(GameTestHelper h, String name) {
        var profile = new GameProfile(UUID.randomUUID(), name); var server = h.getLevel().getServer();
        var p = new ServerPlayer(server, h.getLevel(), profile, ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), p, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
        };
        p.setGameMode(GameType.SURVIVAL);
        for (int i = 0; i < 61; i++) p.tick();
        h.setBlock(new BlockPos(0, 1, 0), Blocks.STONE);
        p.setPos(h.absolutePos(new BlockPos(0, 2, 0)).getBottomCenter());
        h.getLevel().addNewPlayer(p); return p;
    }
    /** What the server does when a player's connection is lost. */
    private static void drop(ServerPlayer player) { player.connection.onDisconnect(new DisconnectionDetails(Component.literal("Disconnected"))); }
    private static CivicData.Claim claimAround(GameTestHelper h) {
        var d = CivicData.get(h.getLevel().getServer()); var c = new CivicData.Claim();
        c.at = new CivicData.Address("minecraft:overworld", h.absolutePos(new BlockPos(0, 1, 0))); c.owner = new CivicData.Owner(UUID.randomUUID(), false);
        c.tier = 1; c.energy = 200 * CivicData.Claim.COAL; c.lastUpdate = System.currentTimeMillis();
        d.claims.put(c.at, c); d.rebuildIndex(); return c;
    }
    private static void unclaim(GameTestHelper h, CivicData.Claim c) { var d = CivicData.get(h.getLevel().getServer()); d.claims.remove(c.at); d.rebuildIndex(); }

    @GameTest(template = "empty") public static void aBodyStaysHalfAMinuteOnTheFrontier(GameTestHelper h) {
        var p = player(h, "drifter"); p.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        long now = System.currentTimeMillis(); drop(p);
        var body = LogoutBody.of(p);
        h.assertTrue(body != null && !p.isRemoved() && !p.hasDisconnected(), "A player who logs out on the frontier leaves their body in the world");
        h.assertTrue(!body.hasChannel(ResourceLocation.fromNamespaceAndPath("civilization", "anything")), "The server can ask a body's connection what it carries, as it asks every player's, and the answer is nothing");
        body.pass(now + 29 * SECOND);
        h.assertTrue(!p.isRemoved() && LogoutBody.of(p) == body, "The body is still there after 29 seconds");
        body.pass(now + 31 * SECOND);
        h.assertTrue(p.isRemoved() && p.hasDisconnected() && p.getInventory().countItem(Items.IRON_INGOT) == 5
                && h.getLevel().getEntitiesOfClass(LootBagEntity.class, p.getBoundingBox().inflate(3)).isEmpty(), "After half a minute the player leaves with everything they carried");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aKilledBodyLeavesItsLootBag(GameTestHelper h) {
        var p = player(h, "sleeper"); p.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        long now = System.currentTimeMillis(); drop(p);
        var body = LogoutBody.of(p); h.assertTrue(body != null, "The body stays");
        LootBagGameTests.die(p);
        var bags = h.getLevel().getEntitiesOfClass(LootBagEntity.class, p.getBoundingBox().inflate(3));
        try {
            h.assertTrue(bags.size() == 1 && bags.getFirst().contents().countItem(Items.IRON_INGOT) == 5 && p.getInventory().isEmpty(), "Killing the body leaves its goods in a loot bag");
            body.pass(now);
            h.assertTrue(p.isRemoved() && p.hasDisconnected(), "A dead body leaves at once, so its owner comes back to the respawn screen");
        } finally { bags.forEach(net.minecraft.world.entity.Entity::discard); }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "claim-aSafeZoneLetsAPlayerLeaveAtOnceUnlessMarked") public static void aSafeZoneLetsAPlayerLeaveAtOnceUnlessMarked(GameTestHelper h) {
        var claim = claimAround(h);
        try {
            var guest = player(h, "guest"); drop(guest);
            h.assertTrue(LogoutBody.of(guest) == null && guest.isRemoved() && guest.hasDisconnected(), "A player who logs out in a safe zone leaves at once");
            var outlaw = player(h, "outlaw"); long now = System.currentTimeMillis(); SafeZone.mark(outlaw, now); drop(outlaw);
            var body = LogoutBody.of(outlaw);
            h.assertTrue(body != null && !outlaw.isRemoved(), "A marked player's body stays even in a safe zone");
            body.pass(now + SafeZone.MARK_MILLIS - SECOND);
            h.assertTrue(!outlaw.isRemoved(), "The body stays for as long as the mark lasts");
            body.pass(now + SafeZone.MARK_MILLIS + SECOND);
            h.assertTrue(outlaw.isRemoved(), "The body leaves when the mark ends");
        } finally { unclaim(h, claim); }
        h.succeed();
    }

    @GameTest(template = "empty") public static void theDeadAndPitFightersLeaveNoBody(GameTestHelper h) {
        var dead = player(h, "dead"); LootBagGameTests.die(dead); drop(dead);
        h.assertTrue(LogoutBody.of(dead) == null && dead.isRemoved(), "A player who logs out dead leaves no body");
        var fighter = player(h, "fighter"); var d = ArenaData.get(h.getLevel().getServer());
        var pit = new ArenaData.Pit(); pit.at = ArenaService.address(h.getLevel(), h.absolutePos(new BlockPos(0, 1, 0))); pit.fighters[0] = fighter.getUUID(); d.pits.put(pit.at, pit);
        try { drop(fighter); } finally { d.pits.remove(pit.at); }
        h.assertTrue(LogoutBody.of(fighter) == null && fighter.isRemoved(), "A pit fighter leaves at once and the pit settles their match");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aSecondLoginOrAKickEndsTheBody(GameTestHelper h) {
        var p = player(h, "returning"); long now = System.currentTimeMillis(); drop(p);
        var body = LogoutBody.of(p); h.assertTrue(body != null, "The body stays");
        // What the server asks of an online player whose account logs in again, is kicked, or is online at shutdown.
        p.connection.disconnect(Component.literal("You logged in from another location"));
        h.assertTrue(!p.isRemoved(), "The body is not torn out mid-tick");
        body.pass(now);
        h.assertTrue(p.isRemoved() && p.hasDisconnected(), "The body goes at its next tick, as the player was when they came back");
        var twice = player(h, "twice"); twice.connection.onDisconnect(new DisconnectionDetails(PlayerList.DUPLICATE_LOGIN_DISCONNECT_MESSAGE));
        h.assertTrue(LogoutBody.of(twice) == null && twice.isRemoved(), "A player replaced by their own second login leaves no body to block it");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aBlowPushesTheBody(GameTestHelper h) {
        var p = player(h, "struck"); var striker = LootBagGameTests.player(h.getLevel(), "striker", p.position().add(0, 0, -1.5));
        long now = System.currentTimeMillis(); drop(p);
        var body = LogoutBody.of(p); h.assertTrue(body != null, "The body stays");
        double from = p.getZ(); striker.attack(p);
        for (int i = 0; i < 20; i++) body.pass(now);
        h.assertTrue(p.getHealth() < p.getMaxHealth() && p.getZ() > from + 1, "A blow hurts the body and throws it back as it would the player, not " + (p.getZ() - from) + " blocks");
        body.pass(now + 31 * SECOND);
        h.succeed();
    }

    @GameTest(template = "empty") public static void aBodyFallsAndIsHurtByTheFall(GameTestHelper h) {
        // The test's own space is roofed, so the fall is onto a floor laid above the roof.
        var floor = new BlockPos(0, 8, 0); h.setBlock(floor, Blocks.STONE);
        var p = player(h, "jumper"); double ground = h.absolutePos(floor.above()).getY(); p.setPos(p.getX(), ground + 8, p.getZ());
        long now = System.currentTimeMillis();
        try {
            drop(p);
            var body = LogoutBody.of(p); h.assertTrue(body != null, "The body stays");
            for (int i = 0; i < 60 && !p.onGround(); i++) body.pass(now);
            h.assertTrue(p.onGround() && Math.abs(p.getY() - ground) < .01, "A body left in the air falls to the ground, not to " + (p.getY() - ground) + " above it");
            h.assertTrue(p.getHealth() == p.getMaxHealth() - 5, "An eight-block fall costs the body five health as it would the player, leaving " + p.getHealth());
            body.pass(now + 31 * SECOND);
        } finally { h.setBlock(floor, Blocks.AIR); }
        h.succeed();
    }
}
