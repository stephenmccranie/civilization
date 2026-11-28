package dev.civilization;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public final class SafeZoneGameTests {
    private static final String OVERWORLD = "minecraft:overworld";

    /** A real player with only its transport mocked, past spawn protection and standing at the given block. */
    private static ServerPlayer player(GameTestHelper h, String name, BlockPos at) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), profile, ClientInformation.createDefault());
        p.connection = new FakePlayer(h.getLevel(), profile).connection; p.setGameMode(GameType.SURVIVAL);
        for (int i = 0; i < 61; i++) p.tick();
        p.setPos(at.getX() + .5, at.getY(), at.getZ() + .5); return p;
    }
    private static CivicData.Claim homestead(CivicData d, UUID owner, BlockPos pos, long now) {
        var c = new CivicData.Claim(); c.at = new CivicData.Address(OVERWORLD, pos); c.owner = new CivicData.Owner(owner, false);
        c.radius = 32; c.height = 64; c.upkeep = 1; c.coalUnit = 3600000; c.energy = c.coalUnit * 800; c.lastUpdate = now;
        d.claims.put(c.at, c); d.rebuildIndex(); return c;
    }
    /** One four-point melee hit, free of the victim's hurt cooldown; true when it took health. */
    private static boolean hit(ServerPlayer attacker, ServerPlayer victim) {
        victim.invulnerableTime = 0; float before = victim.getHealth();
        victim.hurt(victim.damageSources().playerAttack(attacker), 4);
        return victim.getHealth() < before;
    }

    @GameTest(template = "empty") public static void newGroundProtectsAfterTenMinutes(GameTestHelper h) {
        var d = new CivicData(); long now = 1000000, delay = CivicConfig.PROTECT_DELAY_MILLIS;
        var owner = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "settler"));
        var c = homestead(d, owner.getUUID(), BlockPos.ZERO, now);
        var old = new BlockPos(10, 0, 0); var ring = new BlockPos(40, 0, 0);
        h.assertTrue(d.activeAt(OVERWORLD, old, now) == c, "A claim that predates the delay protects at once");
        c.acquire(c.owner, now);
        h.assertTrue(d.activeAt(OVERWORLD, old, now + delay - 1) == null && d.activeAt(OVERWORLD, old, now + delay) == c, "Newly claimed ground protects ten minutes later");
        long later = now + delay;
        CivicService.tier(d, c, owner, ClaimTier.ESTATE, later);
        h.assertTrue(c.radius == 64 && d.activeAt(OVERWORLD, old, later) == c && d.activeAt(OVERWORLD, ring, later) == null, "An enlargement keeps the old ground protected and delays the new ring");
        var restored = CivicData.load(d.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        var copy = restored.claims.get(c.at);
        h.assertTrue(restored.activeAt(OVERWORLD, old, later + 1) == copy && restored.activeAt(OVERWORLD, ring, later + delay - 1) == null
                && restored.activeAt(OVERWORLD, ring, later + delay) == copy, "The delay survives a restart and ends on time");
        var lapsed = homestead(d, UUID.randomUUID(), new BlockPos(1000, 0, 0), now); lapsed.energy = 0;
        var fuel = new LandCoalInventory(d, lapsed, owner); fuel.setItem(0, KilnContent.MINERAL_COAL.toStack(4));
        h.assertTrue(lapsed.owner.id().equals(owner.getUUID()) && lapsed.energy == 4 * lapsed.coalUnit
                && lapsed.protectsFrom > System.currentTimeMillis() && lapsed.settledRadius == 0, "Fuelling a lapsed claim takes it over as new ground");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aPlayersHitStopsNaturalHealingForHalfAMinute(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(1, 2, 1)); var attacker = player(h, "attacker", at); var victim = player(h, "victim", at.offset(1, 0, 0)); var faller = player(h, "faller", at.offset(2, 0, 0));
        long now = System.currentTimeMillis();
        h.assertTrue(hit(attacker, victim), "The hit lands on the frontier");
        faller.hurt(faller.damageSources().generic(), 4);
        for (var p : java.util.List.of(victim, faller)) { var food = CalorieFoodData.of(p); food.reserve().set(1000); for (int i = 0; i < 80; i++) food.tick(p); }
        h.assertTrue(victim.getHealth() == victim.getMaxHealth() - 4 && SafeZone.wounded(victim, now), "A player hurt by another does not heal while the wound is fresh, but has " + victim.getHealth());
        h.assertTrue(faller.getHealth() == faller.getMaxHealth() - 3, "Harm from anything else leaves natural healing running, but left " + faller.getHealth());
        h.assertTrue(!SafeZone.wounded(victim, now + SafeZone.WOUND_MILLIS + 1000) && !SafeZone.wounded(attacker, now), "The wound lasts half a minute and is the victim's alone");
        h.succeed();
    }

    @GameTest(template = "empty") public static void hitsLandOnlyWithBothPlayersOnTheFrontier(GameTestHelper h) {
        var d = CivicData.get(h.getLevel().getServer()); var pos = new BlockPos(230000, 64, 200000); var outside = pos.offset(40, 0, 0);
        var owner = player(h, "owner", pos); var visitor = player(h, "visitor", pos.offset(2, 0, 0)); var rider = player(h, "rider", outside);
        var c = homestead(d, owner.getUUID(), pos, System.currentTimeMillis());
        try {
            h.assertTrue(!hit(owner, visitor), "An owner cannot hurt a visitor inside the claim");
            h.assertTrue(!hit(rider, visitor), "No hit lands into a claim");
            h.assertTrue(!hit(owner, rider), "No hit lands out of a claim");
            var bullet = new PatersonBullet(FirearmContent.BULLET.get(), h.getLevel());
            visitor.invulnerableTime = 0; visitor.hurt(bullet.source(rider), 8);
            h.assertTrue(visitor.getHealth() == visitor.getMaxHealth(), "A bullet obeys the same rule");
            long now = System.currentTimeMillis();
            h.assertTrue(!SafeZone.marked(owner, now) && !SafeZone.marked(rider, now), "A refused hit marks nobody");
            c.energy = 0;
            h.assertTrue(hit(owner, visitor), "An unpowered claim is frontier");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }

    @GameTest(template = "empty") public static void aMarkedPlayerCarriesTheFrontier(GameTestHelper h) {
        var d = CivicData.get(h.getLevel().getServer()); var pos = new BlockPos(231000, 64, 200000); var outside = pos.offset(40, 0, 0);
        var bandit = player(h, "bandit", outside); var trader = player(h, "trader", outside.offset(2, 0, 0)); var townsman = player(h, "townsman", pos);
        var c = homestead(d, townsman.getUUID(), pos, System.currentTimeMillis());
        try {
            h.assertTrue(hit(bandit, trader), "A hit lands with both players on the frontier");
            long now = System.currentTimeMillis();
            h.assertTrue(SafeZone.marked(bandit, now) && !SafeZone.marked(trader, now), "Hurting a player marks the attacker alone");
            h.assertTrue(!SafeZone.marked(bandit, now + SafeZone.MARK_MILLIS), "The mark ends five minutes after the last hit");
            bandit.setPos(pos.getX() + 2.5, pos.getY(), pos.getZ() + .5);
            h.assertTrue(hit(trader, bandit), "A marked player can be hurt inside a claim");
            h.assertTrue(SafeZone.marked(trader, System.currentTimeMillis()), "Fighting back marks the victim too");
            h.assertTrue(!hit(bandit, townsman), "A marked player still cannot hurt someone the claim protects");
            h.assertTrue(hit(townsman, bandit) && SafeZone.marked(townsman, System.currentTimeMillis()), "Anyone can hit a marked player from inside a claim, and is marked for it");
            h.assertTrue(hit(bandit, townsman), "Two marked players fight on inside a claim");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
}
