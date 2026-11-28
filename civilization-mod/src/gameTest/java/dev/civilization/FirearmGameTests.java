package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("civilization") @PrefixGameTestTemplate(false)
public final class FirearmGameTests {
    private static net.neoforged.neoforge.common.util.FakePlayer player(GameTestHelper h){var p=new net.neoforged.neoforge.common.util.FakePlayer(h.getLevel(),new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"paterson"));p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setPos(h.absolutePos(new BlockPos(3,3,3)).getCenter());p.setItemInHand(InteractionHand.MAIN_HAND,FirearmContent.PATERSON.toStack());return p;}
    @GameTest(template="industrial") public static void reloadCustodyAndCadence(GameTestHelper h){
        var p=player(h);var s=p.getMainHandItem();h.assertTrue(!PatersonItem.reload(p)&&!PatersonItem.fire(p),"Empty gun cannot reload/fire without ammo");p.getCooldowns().removeCooldown(s.getItem());p.getInventory().setItem(1,FirearmContent.AMMO.toStack(3));
        h.assertTrue(PatersonItem.reload(p),"Inventory ammo starts reload");((PatersonItem)s.getItem()).inventoryTick(s,h.getLevel(),p,0,false);h.assertTrue(!PatersonItem.reloading(s)&&PatersonItem.inventoryAmmo(p)==3,"Switch cancels without consuming ammunition");
        PatersonItem.reload(p);var t=PatersonItem.state(s);t.putLong("reloadEnd",h.getLevel().getGameTime());s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(t));((PatersonItem)s.getItem()).inventoryTick(s,h.getLevel(),p,0,true);
        h.assertTrue(PatersonItem.rounds(s)==3&&PatersonItem.inventoryAmmo(p)==0,"Partial reload conserves three rounds");h.assertTrue(PatersonItem.rounds(s.copy())==3,"Loaded state survives stack copy");
        h.assertTrue(!PatersonItem.fire(p),"Loaded gun requires manual cocking");
        h.assertTrue(PatersonItem.cock(p)&&PatersonItem.armed(s),"R cocks loaded hammer");var armed=PatersonItem.state(s);armed.putLong("cockTick",h.getLevel().getGameTime()-6);s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(armed));
        h.assertTrue(PatersonItem.fire(p)&&PatersonItem.rounds(s)==2,"Successful shot consumes exactly one round");h.assertTrue(!PatersonItem.fire(p)&&PatersonItem.rounds(s)==2,"Packet repetition cannot bypass cadence");
        p.getCooldowns().removeCooldown(s.getItem());h.assertTrue(!PatersonItem.fire(p)&&!PatersonItem.armed(s),"Every shot lowers hammer and requires cocking again");
        p.getInventory().setItem(1,FirearmContent.AMMO.toStack(2));h.assertTrue(PatersonItem.cock(p)&&PatersonItem.reload(p)&&!PatersonItem.armed(s),"Partial reload lowers cocked hammer");
        var partial=PatersonItem.state(s);partial.putLong("reloadEnd",h.getLevel().getGameTime());s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(partial));((PatersonItem)s.getItem()).inventoryTick(s,h.getLevel(),p,0,true);
        h.assertTrue(PatersonItem.rounds(s)==4&&PatersonItem.inventoryAmmo(p)==0&&!PatersonItem.armed(s),"Partial reload preserves existing chambers and leaves hammer down");h.succeed();
    }
    @GameTest(template="industrial") public static void sweptDamageAndWallStops(GameTestHelper h){
        var l=h.getLevel();var p=player(h);var start=h.absolutePos(new BlockPos(4,5,4)).getCenter();
        for(var at:BlockPos.betweenClosed(BlockPos.containing(start).offset(-1,-1,-1),BlockPos.containing(start).offset(7,2,1)))l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        var pig=EntityType.PIG.create(l);pig.setNoAi(true);pig.setNoGravity(true);pig.setPos(start.add(4,0,0));l.addFreshEntity(pig);float health=pig.getHealth();
        var bullet=new PatersonBullet(FirearmContent.BULLET.get(),l);bullet.setOwner(p);bullet.setPos(start);bullet.setDeltaMovement(6,0,0);l.addFreshEntity(bullet);bullet.tick();h.assertTrue(bullet.isRemoved()&&pig.getHealth()<health,"Fast swept projectile damages entity between tick endpoints");
        pig.setHealth(health);pig.invulnerableTime=0;l.setBlockAndUpdate(BlockPos.containing(start.add(2,0,0)),Blocks.STONE.defaultBlockState());var blocked=new PatersonBullet(FirearmContent.BULLET.get(),l);blocked.setOwner(p);blocked.setPos(start);blocked.setDeltaMovement(6,0,0);l.addFreshEntity(blocked);blocked.tick();h.assertTrue(blocked.isRemoved()&&pig.getHealth()==health,"Solid block stops shot before target; no penetration");pig.discard();h.succeed();
    }
    @GameTest(template="industrial") public static void gravityAndSavedFlight(GameTestHelper h){var l=h.getLevel();var b=new PatersonBullet(FirearmContent.BULLET.get(),l);var pos=h.absolutePos(new BlockPos(6,6,6)).getCenter();for(var at:BlockPos.betweenClosed(BlockPos.containing(pos).offset(-1,-1,-1),BlockPos.containing(pos).offset(2,2,1)))l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());b.setPos(pos);b.setDeltaMovement(.5,0,0);l.addFreshEntity(b);b.tick();h.assertTrue(b.getDeltaMovement().y<0&&b.getDeltaMovement().x<.5,"Bullet drop and drag apply per tick");var tag=new net.minecraft.nbt.CompoundTag();b.saveWithoutId(tag);var copy=new PatersonBullet(FirearmContent.BULLET.get(),l);copy.load(tag);h.assertTrue(copy.tickCount==b.tickCount,"Saved flight retains age instead of resetting lifetime");b.discard();h.succeed();}

    /** A still pillager in the open, with what it wears already counted. */
    private static LivingEntity target(GameTestHelper h, ItemStack... worn) {
        var mob = EntityType.PILLAGER.create(h.getLevel()); mob.setNoAi(true); mob.setNoGravity(true); mob.setPos(h.absolutePos(new BlockPos(3, 1, 2)).getBottomCenter());
        for (var piece : worn) mob.setItemSlot(mob.getEquipmentSlotForItem(piece), piece);
        h.getLevel().addFreshEntity(mob); mob.tick(); return mob;
    }
    /** The health one bullet takes, flown level for a single tick from two blocks west of the target at the given height above its feet. */
    private static float shot(GameTestHelper h, LivingEntity target, double height) {
        float before = target.getHealth(); target.invulnerableTime = 0;
        var bullet = new PatersonBullet(FirearmContent.BULLET.get(), h.getLevel()); bullet.setOwner(player(h));
        bullet.setPos(target.getX() - 2, target.getY() + height, target.getZ()); bullet.setDeltaMovement(5, 0, 0);
        h.getLevel().addFreshEntity(bullet); bullet.tick();
        h.assertTrue(bullet.isRemoved(), "A bullet stops at what it meets");
        return before - target.getHealth();
    }

    @GameTest(template = "empty") public static void armourGivesABulletHalfItsProtectionAndItsEnchantmentsNone(GameTestHelper h) {
        var bare = target(h);
        h.assertTrue(shot(h, bare, 1) == 8, "A body shot on bare skin does the bullet's eight");
        bare.discard();
        var plain = target(h, new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS));
        float usual = 8 - CombatRules.getDamageAfterAbsorb(plain, 8, plain.damageSources().generic(), plain.getArmorValue(), (float)plain.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        float taken = shot(h, plain, 1);
        h.assertTrue(usual > 2 && Math.abs(taken - (8 - usual / 2)) < .001, "Iron that would stop " + usual + " of eight stops half of that from a bullet, which did " + taken);
        plain.discard();
        // Only a player's armour ever wears, so the wear is checked on one, along with the same half.
        var shooter = LootBagGameTests.player(h.getLevel(), "shooter", plain.position().add(-3, 0, 0)); var wearer = LootBagGameTests.player(h.getLevel(), "wearer", plain.position());
        wearer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE)); wearer.doTick();
        float stopped = 8 - CombatRules.getDamageAfterAbsorb(wearer, 8, wearer.damageSources().generic(), wearer.getArmorValue(), (float)wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        float health = wearer.getHealth(); wearer.hurt(new PatersonBullet(FirearmContent.BULLET.get(), h.getLevel()).source(shooter), 8);
        h.assertTrue(stopped > 0 && Math.abs(health - wearer.getHealth() - (8 - stopped / 2)) < .001, "A player's chestplate that would stop " + stopped + " stops half of that too; the bullet did " + (health - wearer.getHealth()));
        h.assertTrue(wearer.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() > 0, "A player's armour wears under a bullet as under any blow");
        var protection = h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
        var charmed = new ItemStack[] {new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS)};
        for (var piece : charmed) piece.enchant(protection, 4);
        var warded = target(h, charmed); float warding = shot(h, warded, 1);
        h.assertTrue(Math.abs(warding - taken) < .001, "Protection enchantments stop nothing of a bullet, which did " + warding + " against " + taken);
        warded.discard();
        var plated = target(h, new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS));
        float through = shot(h, plated, 1);
        h.assertTrue(through >= 8 * .6f && through < 8, "The best armour stops something, and at most 40%, of a bullet, which did " + through);
        plated.discard(); h.succeed();
    }

    @GameTest(template = "empty") public static void aHeadshotDoesHalfAgainUnlessAHelmetIsWorn(GameTestHelper h) {
        var bare = target(h); float head = shot(h, bare, bare.getEyeHeight());
        h.assertTrue(head == 8 * PatersonBullet.HEADSHOT, "A shot to a bare head does half as much again, not " + head);
        bare.discard();
        var capped = target(h, new ItemStack(Items.LEATHER_HELMET)); float helmeted = shot(h, capped, capped.getEyeHeight());
        h.assertTrue(helmeted > 7 && helmeted <= 8, "Any helmet cancels the headshot, leaving a body shot less the cap's own armour, not " + helmeted);
        capped.discard(); h.succeed();
    }

    @GameTest(template = "empty") public static void aShieldStopsAThrownStoneButNotABullet(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(3, 1, 2)).getBottomCenter();
        var shooter = LootBagGameTests.player(h.getLevel(), "shooter", at.add(-3, 0, 0)); var guard = LootBagGameTests.player(h.getLevel(), "guard", at);
        // Facing west, towards the shot, with the shield up for longer than the moment it takes to raise.
        guard.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD)); guard.setYRot(90); guard.setYHeadRot(90); guard.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) guard.doTick();
        h.assertTrue(guard.isBlocking(), "The guard has the shield raised");
        var bullet = new PatersonBullet(FirearmContent.BULLET.get(), h.getLevel()); bullet.setPos(guard.position().add(-2, 1, 0));
        guard.hurt(guard.damageSources().thrown(bullet, shooter), 8);
        h.assertTrue(guard.getHealth() == guard.getMaxHealth(), "A raised shield stops what is thrown at it");
        guard.invulnerableTime = 0; guard.hurt(bullet.source(shooter), 8);
        h.assertTrue(guard.getHealth() == guard.getMaxHealth() - 8, "A bullet passes the shield, leaving " + guard.getHealth());
        h.succeed();
    }

    @GameTest(template = "empty") public static void aBulletPassesTheOpenHalfOfACutWall(GameTestHelper h) {
        var behind = target(h); var wall = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlockAndUpdate(wall, CutGeometry.state(new AABB(0, 0, 0, 1, .5, 1)));
        ((CutBlockEntity)h.getLevel().getBlockEntity(wall)).material(Blocks.BRICKS.defaultBlockState());
        h.assertTrue(shot(h, behind, 1.25) == 0, "The solid lower half of a cut block stops a bullet");
        h.assertTrue(shot(h, behind, 1.75) > 0, "A bullet through the open upper half reaches whoever stands behind it");
        behind.discard(); h.succeed();
    }
}
