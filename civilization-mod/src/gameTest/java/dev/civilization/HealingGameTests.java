package dev.civilization;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The bandage, and the instant healing and escapes that Survival play can no longer come by. */
@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public final class HealingGameTests {
    /**
     * A fed player at half health, held still in the test's space with three bandages in hand. Another player's blow
     * has just left the wound, so natural healing waits and only the bandage mends.
     */
    private static ServerPlayer patient(GameTestHelper h, String name) {
        var p = LootBagGameTests.player(h.getLevel(), name, h.absolutePos(new BlockPos(2, 1, 2)).getBottomCenter());
        p.hurt(p.damageSources().playerAttack(LootBagGameTests.player(h.getLevel(), "attacker", p.position().add(1, 0, 0))), 2);
        h.assertTrue(SafeZone.wounded(p, System.currentTimeMillis()), "Another player's hit leaves a fresh wound");
        p.setNoGravity(true); p.setHealth(10); CalorieFoodData.of(p).reserve().set(1000);
        p.setItemInHand(InteractionHand.MAIN_HAND, WorkshopContent.BANDAGE.toStack(3)); return p;
    }
    private static boolean startsBinding(GameTestHelper h, ServerPlayer p) {
        return p.getMainHandItem().use(h.getLevel(), p, InteractionHand.MAIN_HAND).getResult().consumesAction() && p.isUsingItem();
    }
    /** The server's ticks for a player who keeps the use button held. */
    private static void hold(ServerPlayer p, int ticks) { for (int i = 0; i < ticks; i++) p.doTick(); }

    @GameTest(template = "empty") public static void aBandageMendsAHeartForEveryTwoSecondsHeld(GameTestHelper h) {
        var p = patient(h, "patient"); var bandages = p.getMainHandItem(); var food = CalorieFoodData.of(p);
        h.assertTrue(startsBinding(h, p), "A hurt player starts binding the wound");
        hold(p, BandageItem.TICKS - 1);
        h.assertTrue(p.getHealth() == 10 && bandages.getCount() == 3, "Nothing mends before the two seconds are up");
        double before = food.reserve().calories(); hold(p, 1);
        h.assertTrue(p.getHealth() == 12 && bandages.getCount() == 2 && !p.isUsingItem(), "Two seconds mend one heart and spend one bandage, leaving health " + p.getHealth() + " and " + bandages.getCount());
        h.assertTrue(Math.abs(before - food.reserve().calories() - 40) < 1, "A bandaged heart costs the 40 kcal natural healing would pay, not " + (before - food.reserve().calories()));
        h.assertTrue(startsBinding(h, p), "Holding on starts the next bandage");
        hold(p, BandageItem.TICKS);
        h.assertTrue(p.getHealth() == 14 && bandages.getCount() == 1, "The next two seconds mend the next heart, while the fresh wound keeps natural healing waiting");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aBandageNeedsAWoundAFedBodyAndAWalkingPace(GameTestHelper h) {
        var p = patient(h, "runner"); var bandages = p.getMainHandItem();
        h.assertTrue(startsBinding(h, p), "A hurt player starts binding the wound");
        p.setSprinting(true); hold(p, BandageItem.TICKS + 1);
        h.assertTrue(p.getHealth() == 10 && bandages.getCount() == 3 && !p.isUsingItem(), "Sprinting ends the binding with nothing mended or spent");
        p.setSprinting(false); CalorieFoodData.of(p).reserve().set(0);
        h.assertTrue(!startsBinding(h, p), "A starving body cannot pay to mend, so the bandage is refused");
        CalorieFoodData.of(p).reserve().set(1000); p.setHealth(p.getMaxHealth());
        h.assertTrue(!startsBinding(h, p), "An unhurt player has nothing to bind");
        h.succeed();
    }

    /** Everything thirty kills by a player yield from a creature's loot table; a roll of none of an item yields nothing. */
    private static ArrayList<Item> drops(GameTestHelper h, EntityType<?> type) {
        var level = h.getLevel(); var killer = LootBagGameTests.player(level, "hunter", h.absolutePos(new BlockPos(2, 1, 2)).getBottomCenter());
        var creature = type.create(level); var found = new ArrayList<Item>();
        var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("entities/" + EntityType.getKey(type).getPath())));
        var params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, creature).withParameter(LootContextParams.ORIGIN, killer.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(killer)).withParameter(LootContextParams.ATTACKING_ENTITY, killer)
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, killer).create(LootContextParamSets.ENTITY);
        for (int i = 0; i < 30; i++) table.getRandomItems(params).forEach(stack -> { if (!stack.isEmpty()) found.add(stack.getItem()); });
        return found;
    }

    @GameTest(template = "empty") public static void nothingDropsARetiredItem(GameTestHelper h) {
        var evoker = drops(h, EntityType.EVOKER);
        h.assertTrue(evoker.contains(Items.EMERALD) && !evoker.contains(Items.TOTEM_OF_UNDYING), "An evoker still drops emeralds but no totem: " + evoker);
        var enderman = drops(h, EntityType.ENDERMAN);
        h.assertTrue(enderman.contains(Items.ENDER_PEARL), "An enderman still drops pearls: " + enderman);
        for (var form : new Item[] {Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW})
            h.assertTrue(VanillaRetirement.retired(PotionContents.createItemStack(form, Potions.STRONG_HEALING)) && VanillaRetirement.retired(PotionContents.createItemStack(form, Potions.LONG_REGENERATION))
                    && !VanillaRetirement.retired(PotionContents.createItemStack(form, Potions.SWIFTNESS)), "Healing and regeneration are retired in every form, and other potions are not");
        h.assertTrue(!VanillaRetirement.retired(new ItemStack(Items.GOLDEN_APPLE)) && VanillaRetirement.retired(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE)), "Only the enchanted golden apple is retired");
        h.succeed();
    }

    @GameTest(template = "empty") public static void aPearlIsKeptAndNeverThrown(GameTestHelper h) {
        var player = LootBagGameTests.player(h.getLevel(), "thrower", h.absolutePos(new BlockPos(2, 1, 2)).getBottomCenter());
        var pearls = new ItemStack(Items.ENDER_PEARL, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, pearls);
        player.gameMode.useItem(player, h.getLevel(), pearls, InteractionHand.MAIN_HAND);
        h.assertTrue(pearls.getCount() == 4 && h.getLevel().getEntitiesOfClass(ThrownEnderpearl.class, player.getBoundingBox().inflate(8)).isEmpty(),
                "A used pearl stays in the hand and none flies: " + pearls.getCount() + " left");
        h.assertTrue(!VanillaRetirement.retired(pearls) && h.getLevel().getRecipeManager().byKey(ResourceLocation.withDefaultNamespace("ender_eye")).isPresent(),
                "A pearl is not retired and still makes an Eye of Ender");
        h.succeed();
    }

    @GameTest(template = "empty") public static void nothingBrewsOrCraftsWhatIsRetired(GameTestHelper h) {
        var brewing = h.getLevel().potionBrewing(); var awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        h.assertTrue(brewing.hasMix(awkward, new ItemStack(Items.SUGAR)), "Other potions still brew");
        h.assertTrue(!brewing.hasMix(awkward, new ItemStack(Items.GLISTERING_MELON_SLICE)) && !brewing.hasMix(awkward, new ItemStack(Items.GHAST_TEAR)), "Nothing brews healing or regeneration");
        h.assertTrue(h.getLevel().getRecipeManager().byKey(ResourceLocation.withDefaultNamespace("mace")).isEmpty(), "The mace cannot be crafted");
        var apple = new ItemStack(Items.GOLDEN_APPLE).get(DataComponents.FOOD).effects();
        h.assertTrue(apple.stream().anyMatch(given -> given.effect().is(MobEffects.ABSORPTION)) && apple.stream().noneMatch(given -> given.effect().is(MobEffects.REGENERATION)),
                "A golden apple keeps its absorption and loses its regeneration");
        h.succeed();
    }
}
