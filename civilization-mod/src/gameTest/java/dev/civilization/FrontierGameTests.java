package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.ArrayList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public class FrontierGameTests {
    @GameTest(template="industrial")
    public static void tinyUraniumPocketsActuallyReplaceHostRock(GameTestHelper h){
        var level=h.getLevel();var p=h.absolutePos(new BlockPos(6,2,6));
        var proxy=(net.minecraft.world.level.WorldGenLevel)java.lang.reflect.Proxy.newProxyInstance(
                net.minecraft.world.level.WorldGenLevel.class.getClassLoader(),new Class<?>[]{net.minecraft.world.level.WorldGenLevel.class},
                (object,method,args)->{
                    if(method.getName().equals("getSeed"))throw new AssertionError("Uranium pockets must not read the world seed for district selection");
                    return method.invoke(level,args);
                });
        var configured=level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(ResourceLocation.parse("civilization:uranium_ore"));
        var config=(net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration)configured.config();
        var random=net.minecraft.util.RandomSource.create(73291);int actual=0,old=0;
        for(int trial=0;trial<64;trial++){
            for(int pass=0;pass<2;pass++){
                for(var q:BlockPos.betweenClosed(p.offset(-2,-1,-2),p.offset(2,2,2)))level.setBlock(q,Blocks.STONE.defaultBlockState(),2);
                var context=new net.minecraft.world.level.levelgen.feature.FeaturePlaceContext<>(java.util.Optional.empty(),proxy,level.getChunkSource().getGenerator(),random,p,config);
                if(pass==0)net.minecraft.world.level.levelgen.feature.Feature.ORE.place(context);
                else FrontierContent.URANIUM_FEATURE.get().place(context);
                int count=0;
                for(var q:BlockPos.betweenClosed(p.offset(-2,-1,-2),p.offset(2,2,2)))if(level.getBlockState(q).is(FrontierContent.URANIUM_ORE.get()))count++;
                h.assertTrue(count<=2,"A small pocket cannot produce a large ore body");
                if(pass==0)old+=count;else actual+=count;
            }
        }
        System.out.println("URANIUM_HOST_ROCK_SAMPLE oldEllipsoidBlocks="+old+" scatteredPocketBlocks="+actual);
        h.assertTrue(actual>=16,"Small finds must produce real, hand-minable ore without district selection");h.succeed();
    }
    @GameTest(template="industrial")
    public static void uraniumPlacementFollowsSurfaceAndKeepsVariedRockCover(GameTestHelper h){
        var level=h.getLevel();var generator=level.getChunkSource().getGenerator();
        var feature=level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                .get(ResourceLocation.parse("civilization:uranium_ore"));
        var mods=feature.placement();
        h.assertTrue(feature.feature().value().feature() instanceof UraniumPocketFeature,"The stable feature ID places small scattered pockets");
        h.assertTrue(mods.size()==9&&mods.get(2) instanceof net.minecraft.world.level.levelgen.placement.HeightmapPlacement
                &&mods.get(3) instanceof net.minecraft.world.level.levelgen.placement.BiomeFilter
                &&mods.get(4) instanceof net.minecraft.world.level.levelgen.placement.RandomOffsetPlacement,
                "Classify the surface biome before entering rock; no absolute ore-height range");
        var context=new net.minecraft.world.level.levelgen.placement.PlacementContext(level,generator,java.util.Optional.of(feature));
        var pos=h.absolutePos(new BlockPos(2,1,2));var random=net.minecraft.util.RandomSource.create(29171);
        int attempts=0;
        for(int i=0;i<4096;i++)attempts+=mods.getFirst().getPositions(context,random,pos).count();
        h.assertTrue(attempts>400&&attempts<650,"The native rarity filter keeps about one attempt per eight eligible chunks");
        var surface=mods.get(2).getPositions(context,random,pos).findFirst().orElseThrow();
        int shallow=999,deep=0;
        for(int i=0;i<200;i++){
            var ore=surface;
            for(int m=4;m<mods.size();m++)ore=mods.get(m).getPositions(context,random,ore).findFirst().orElseThrow();
            int cover=surface.getY()-ore.getY();shallow=Math.min(shallow,cover);deep=Math.max(deep,cover);
            h.assertTrue(cover>=4&&cover<=80&&ore.getX()==surface.getX()&&ore.getZ()==surface.getZ(),"Only bedrock depth changes after surface classification");
        }
        h.assertTrue(shallow<32&&deep>52,"Both shallower finds and deeper cave discoveries remain possible");
        h.succeed();
    }
    @GameTest(template = "empty", templateNamespace = "civilization")
    public static void uraniumRegionsCoverEveryOverworldClimate(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        TagKey<Biome> uranium = TagKey.create(Registries.BIOME,
                ResourceLocation.fromNamespaceAndPath("civilization", "uranium_regions"));
        for (String name : new String[] { "meadow", "grove", "snowy_slopes", "cherry_grove",
                "windswept_savanna", "savanna_plateau", "old_growth_pine_taiga", "old_growth_spruce_taiga", "desert", "plains", "river", "ocean", "jungle" }) {
            var key = ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(name));
            helper.assertTrue(biomes.getHolderOrThrow(key).is(uranium), name + " permits uranium");
        }
        for (String name : new String[] { "nether_wastes", "the_end" }) {
            var key = ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(name));
            helper.assertTrue(!biomes.getHolderOrThrow(key).is(uranium), name + " stays outside overworld uranium");
        }
        helper.succeed();
    }

    @GameTest(template="empty")
    public static void depositClimateUsesNativeBiomeTemperature(GameTestHelper h){
        var biomes=h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for(String name:new String[]{"desert","savanna","jungle","plains","forest","taiga","snowy_plains"}){
            var biome=biomes.get(ResourceLocation.withDefaultNamespace(name));
            var climate=DepositDistribution.climate(biome.getBaseTemperature());
            var expected=name.equals("desert")||name.equals("savanna")||name.equals("jungle")?DepositDistribution.Climate.HOT
                    :name.equals("taiga")||name.equals("snowy_plains")?DepositDistribution.Climate.COLD:DepositDistribution.Climate.TEMPERATE;
            h.assertTrue(climate==expected,"Native climate classification: "+name);
        }
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "civilization")
    public static void accessoryColumnKeepsVanillaInventoryCoordinates(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var menu = player.inventoryMenu;
        helper.assertTrue(menu.slots.size() == 49 + Backpack.SLOTS, "46 vanilla slots, three accessory slots, then the pack's");
        for (int i = 0; i < 3; i++) {
            var slot = menu.getSlot(46 + i);
            helper.assertTrue(slot.x == 77 && slot.y == 8 + i * 18,
                    "Accessory should mirror armor above the offhand slot");
            helper.assertTrue(slot.mayPlace(FrontierContent.GEIGER_COUNTER.toStack()), "Counter equips");
            helper.assertTrue(!slot.mayPlace(Items.DIRT.getDefaultInstance()), "Ordinary items cannot equip");
        }
        helper.assertTrue(menu.getSlot(45).x == 77 && menu.getSlot(45).y == 62,
                "Vanilla offhand slot stays in place");
        helper.assertTrue(menu.getSlot(9).y == 84, "Main inventory stays in place");
        var inventory = player.getData(Accessories.INVENTORY);
        inventory.setStackInSlot(1, FrontierContent.GEIGER_COUNTER.toStack());
        menu.clicked(47, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().is(FrontierContent.GEIGER_COUNTER.get())
                && inventory.getStackInSlot(1).isEmpty(), "Player can take off the accessory");
        menu.clicked(48, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty()
                && inventory.getStackInSlot(2).is(FrontierContent.GEIGER_COUNTER.get()),
                "Player can move the accessory between slots");
        var saved = inventory.serializeNBT(helper.getLevel().registryAccess());
        var loaded = new Accessories.AccessoryInventory();
        loaded.deserializeNBT(helper.getLevel().registryAccess(), saved);
        helper.assertTrue(loaded.getStackInSlot(2).is(FrontierContent.GEIGER_COUNTER.get()),
                "Equipped item survives serialization");
        player.setData(Accessories.INVENTORY, loaded);
        helper.assertTrue(menu.getSlot(48).getItem().is(FrontierContent.GEIGER_COUNTER.get()),
                "Menu follows the attachment replaced during player save loading");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "civilization")
    public static void geigerSearchFindsOnlyNearbyLoadedOre(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1));
        level.getChunkAt(origin);
        helper.assertTrue(GeigerSurvey.closestOre(level, origin) > 48 * 48, "No false signal");
        BlockPos edge = origin.above(48);
        level.setBlockAndUpdate(edge, FrontierContent.URANIUM_ORE.get().defaultBlockState());
        helper.assertTrue(GeigerSurvey.closestOre(level, origin) == 48 * 48, "Signal reaches the new boundary");
        level.removeBlock(edge, false);
        BlockPos outside = origin.above(49);
        level.setBlockAndUpdate(outside, FrontierContent.URANIUM_ORE.get().defaultBlockState());
        helper.assertTrue(GeigerSurvey.closestOre(level, origin) > 48 * 48, "Signal stops beyond the boundary");
        level.removeBlock(outside, false);
        BlockPos ore = origin.offset(4, 1, 3);
        level.setBlockAndUpdate(ore, FrontierContent.URANIUM_ORE.get().defaultBlockState());
        helper.assertTrue(GeigerSurvey.closestOre(level, origin) == 26, "Signal reports nearest ore distance");
        level.removeBlock(ore, false);
        helper.assertTrue(GeigerSurvey.closestOre(level, origin) > 48 * 48, "Signal stops after extraction");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "civilization")
    public static void accessoryGoesIntoTheLootBag(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "accessory-death-test"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(new BlockPos(0, 1, 0)).getCenter());
        player.getData(Accessories.INVENTORY).setStackInSlot(2, FrontierContent.GEIGER_COUNTER.toStack());
        var drops = new ArrayList<ItemEntity>();
        var rule = player.level().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean previous = rule.get();
        try {
            rule.set(false, helper.getLevel().getServer());
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(player, player.damageSources().generic(), drops, false));
        } finally {
            rule.set(previous, helper.getLevel().getServer());
        }
        var bags = helper.getLevel().getEntitiesOfClass(LootBagEntity.class, player.getBoundingBox().inflate(2));
        helper.assertTrue(bags.size() == 1 && bags.getFirst().contents().countItem(FrontierContent.GEIGER_COUNTER.get()) == 1,
                "Worn accessory goes into the loot bag with the other drops");
        bags.forEach(net.minecraft.world.entity.Entity::discard);
        helper.assertTrue(player.getData(Accessories.INVENTORY).getStackInSlot(2).isEmpty(),
                "Accessory must not also survive as a copied item");
        player.getData(Accessories.INVENTORY).setStackInSlot(2, FrontierContent.GEIGER_COUNTER.toStack());
        var kept = new ArrayList<ItemEntity>();
        try {
            rule.set(true, helper.getLevel().getServer());
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(player, player.damageSources().generic(), kept, false));
        } finally {
            rule.set(previous, helper.getLevel().getServer());
        }
        helper.assertTrue(kept.isEmpty() && player.getData(Accessories.INVENTORY).getStackInSlot(2)
                .is(FrontierContent.GEIGER_COUNTER.get()), "Keep-inventory preserves accessories");
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(LootBagEntity.class, player.getBoundingBox().inflate(2)).isEmpty(),
                "Keep-inventory leaves no loot bag");
        helper.succeed();
    }
}
