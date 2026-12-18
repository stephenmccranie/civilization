package dev.civilization;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("civilization")
@PrefixGameTestTemplate(false)
public class CivicGameTests {
    private static FakePlayer player(GameTestHelper h) {
        var p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "civic-test")); p.setGameMode(GameType.SURVIVAL); return p;
    }
    private static final long COAL = CivicData.Claim.COAL;
    /** A burning tier I claim, 64 blocks wide, holding 200 Coal. */
    private static CivicData.Claim claim(CivicData d, UUID owner, BlockPos pos, long now) {
        var c = new CivicData.Claim(); c.at = new CivicData.Address("minecraft:overworld", pos); c.owner = new CivicData.Owner(owner, false);
        c.tier = 1; c.energy = COAL * 200; c.lastUpdate = now;
        d.claims.put(c.at, c); d.rebuildIndex(); return c;
    }
    private static void put(CivicData.Shop s, int slot, net.minecraft.world.item.Item item, int count) { s.inventory.set(slot,new ItemStack(item,count)); }
    @GameTest(template = "empty") public static void physicalBarterConservesBothInventories(GameTestHelper h) {
        var d=new CivicData(); var p=player(h); var s=new CivicData.Shop(); s.template=Items.WHEAT.getDefaultInstance(); s.amount=4; s.payment=Items.IRON_INGOT.getDefaultInstance(); s.price=2;
        put(s,0,Items.IRON_INGOT,4); p.getInventory().setItem(0,new ItemStack(Items.WHEAT,12));
        CivicService.trade(d,s,p); CivicService.trade(d,s,p); CivicService.trade(d,s,p);
        h.assertTrue(s.count(s.template)==8 && s.count(s.payment)==0 && CivicItems.count(p,s.template)==4 && CivicItems.count(p,s.payment)==4,"Two barter trades consume finite payment without a third trade"); h.succeed();
    }
    @GameTest(template = "empty") public static void fullInventoriesRejectPartialExchange(GameTestHelper h) {
        var d=new CivicData(); var p=player(h); var s=new CivicData.Shop(); s.template=Items.WHEAT.getDefaultInstance(); s.payment=Items.DIAMOND.getDefaultInstance();
        for(int i=0;i<27;i++) put(s,i,Items.STONE,32); put(s,0,Items.DIAMOND,2); p.getInventory().setItem(0,new ItemStack(Items.WHEAT,1));
        CivicService.trade(d,s,p); h.assertTrue(s.count(s.payment)==2 && CivicItems.count(p,s.template)==1,"Counter cannot accept goods: neither side changes");
        put(s,0,Items.DIAMOND,1); CivicService.trade(d,s,p);
        h.assertTrue(s.count(s.template)==1 && CivicItems.count(p,s.payment)==1,"Outgoing payment frees a slot for incoming goods");
        for(int i=0;i<36;i++) p.getInventory().setItem(i,new ItemStack(Items.STONE,32)); p.getInventory().setItem(0,new ItemStack(Items.WHEAT,2)); put(s,0,Items.DIAMOND,1);
        CivicService.trade(d,s,p); h.assertTrue(s.count(s.payment)==1 && CivicItems.count(p,s.template)==2,"Customer full inventory cannot debit counter"); h.succeed();
    }
    @GameTest(template = "empty") public static void onePaymentCannotBeSpentTwice(GameTestHelper h) {
        var d=new CivicData(); var a=player(h); var b=player(h); var s=new CivicData.Shop(); s.template=Items.WHEAT.getDefaultInstance(); put(s,0,KilnContent.MINERAL_COAL.get(),1);
        a.getInventory().setItem(0,Items.WHEAT.getDefaultInstance()); b.getInventory().setItem(0,Items.WHEAT.getDefaultInstance());
        CivicService.trade(d,s,a); CivicService.trade(d,s,b);
        h.assertTrue(s.count(s.template)==1 && CivicItems.count(a,s.payment)==1 && CivicItems.count(b,s.template)==1,"Only first buyer receives final payment"); h.succeed();
    }
    @GameTest(template = "empty") public static void takeoverDeadlineAndEscrowSurviveSerialization(GameTestHelper h) {
        long now = 1000000; var d = new CivicData(); var seller = UUID.randomUUID(); var buyer = UUID.randomUUID(); var c = claim(d, seller, BlockPos.ZERO, now);
        c.forSale = true; c.buyer = new CivicData.Owner(buyer, false); c.escrow = 400; c.handoverAt = now + CivicData.Claim.MOVE_MILLIS;
        var restored = CivicData.load(d.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        var copy = restored.claims.get(c.at); restored.settle(copy, c.handoverAt + 3600000);
        h.assertTrue(copy.owner.id().equals(buyer) && copy.buyer == null && copy.escrow == 0 && !copy.forSale, "Offline handover resolves exactly once and closes the sale");
        h.assertTrue(copy.energy == 151 * COAL, "Forty-eight hours plus one hour of real upkeep consumed");
        h.assertTrue(restored.parcels.size() == 1 && restored.parcels.getFirst().coal() == 400 && restored.parcels.getFirst().recipient().id().equals(seller), "Seller receives held payment");
        restored.settle(copy, c.handoverAt + 7200000); h.assertTrue(restored.parcels.size() == 1, "Settlement retry cannot duplicate payment"); h.succeed();
    }
    @GameTest(template = "empty") public static void exhaustionCancelsAndRefundsBeforeHandover(GameTestHelper h) {
        long now = 1000000; var d = new CivicData(); var seller = UUID.randomUUID(); var buyer = UUID.randomUUID(); var c = claim(d, seller, BlockPos.ZERO, now);
        c.energy = COAL; c.buyer = new CivicData.Owner(buyer, false); c.escrow = 2; c.handoverAt = now + CivicData.Claim.MOVE_MILLIS;
        d.settle(c, now + CivicData.Claim.MOVE_MILLIS * 2);
        h.assertTrue(c.energy == 0 && c.owner.id().equals(seller) && c.buyer == null && c.escrow == 0, "Exhaustion cancels transfer and protection");
        h.assertTrue(d.parcels.size() == 1 && d.parcels.getFirst().recipient().id().equals(buyer) && d.parcels.getFirst().coal() == 2, "Buyer alone receives full refund");
        h.assertTrue(d.activeAt("minecraft:overworld", BlockPos.ZERO, now + CivicData.Claim.MOVE_MILLIS * 3) == null, "No grace protection");
        d.settle(c, now + CivicData.Claim.MOVE_MILLIS * 3); h.assertTrue(d.parcels.size() == 1, "Refund cannot repeat"); h.succeed();
    }
    @GameTest(template = "empty") public static void saleLocksReserveAndTierButAllowsFuel(GameTestHelper h) {
        var d = new CivicData(); var seller = player(h); var buyer = player(h); long now = System.currentTimeMillis(); var c = claim(d, seller.getUUID(), BlockPos.ZERO, now);
        for (int i = 0; i < 36; i++) buyer.getInventory().setItem(i, KilnContent.MINERAL_COAL.toStack(32)); c.energy = 10 * COAL;
        int price = c.price(); h.assertTrue(price == 5 * 168, "A takeover costs five times a siege's stake, at least a week of upkeep");
        CivicService.buy(d, c, buyer, now, price);
        h.assertTrue(c.buyer == null && CivicItems.count(buyer, KilnContent.MINERAL_COAL.toStack()) == 1152, "A claim not open to sale cannot be bought");
        CivicService.sale(d, c, buyer, now); h.assertTrue(!c.forSale, "Only the owner opens the claim to sale");
        CivicService.sale(d, c, seller, now); CivicService.buy(d, c, seller, now, price);
        h.assertTrue(c.forSale && c.buyer == null, "The owner cannot buy their own claim");
        CivicService.buy(d, c, buyer, now, price - 1); h.assertTrue(c.buyer == null, "A changed price must be reviewed again");
        CivicService.buy(d, c, buyer, now, price);
        h.assertTrue(c.buyer != null && c.escrow == price && c.handoverAt == now + CivicData.Claim.MOVE_MILLIS && CivicItems.count(buyer, KilnContent.MINERAL_COAL.toStack()) == 1152 - price, "The price is paid whole and the owner has 48 hours");
        CivicService.take(d, c, seller, now); CivicService.follow(d, c, 2, now); CivicService.sale(d, c, seller, now);
        h.assertTrue(c.energy == 10 * COAL && c.tier == 1 && c.forSale, "The reserve, tier and sale are locked during the move");
        var coal = KilnContent.MINERAL_COAL.toStack(12); CivicService.feed(d, c, buyer, coal, now);
        h.assertTrue(c.energy == 22 * COAL && c.escrow == price && coal.isEmpty(), "Buyer can keep the hearth fed without repricing"); h.succeed();
    }
    @GameTest(template = "empty") public static void claimBoundsOverlapAndUpkeepScale(GameTestHelper h) {
        var d = new CivicData(); long now = 1000000; var a = claim(d, UUID.randomUUID(), BlockPos.ZERO, now);
        h.assertTrue(a.contains(new BlockPos(-32, -32, -32)) && a.contains(new BlockPos(31, 31, 31)) && !a.contains(new BlockPos(32, 0, 0)) && !a.contains(new BlockPos(0, 32, 0)), "Half-open claim bounds are exact");
        var b = claim(d, UUID.randomUUID(), new BlockPos(64, 0, 0), now);
        h.assertTrue(!d.conflicts(b, now), "Adjacent claims fit without overlap"); b.tier = 2; h.assertTrue(d.conflicts(b, now), "Expansion detects overlap");
        d.settle(a, now + 1000); d.settle(b, now + 1000);
        h.assertTrue(a.energy == 200 * COAL - 1000 && b.energy == 200 * COAL - 4000, "Fourfold area costs fourfold energy");
        b.tier = 0; d.settle(b, now + 2000); h.assertTrue(b.energy == 200 * COAL - 4000 && !b.contains(b.at.pos()), "An unbuilt hearth holds no ground and burns nothing"); h.succeed();
    }
    @GameTest(template = "empty") public static void whitelistAccessRevokesFromOpenContainers(GameTestHelper h) {
        var d = CivicData.get(h.getLevel().getServer()); var leader = player(h); var member = player(h); var outsider = player(h);
        var pos = new BlockPos(200000, 64, 200000); var c = claim(d, leader.getUUID(), pos, System.currentTimeMillis());
        c.whitelist.put(member.getUUID(), "member");
        try {
            h.getLevel().setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState()); var chest = (net.minecraft.world.Container)h.getLevel().getBlockEntity(pos); chest.setItem(0, Items.DIAMOND.getDefaultInstance());
            h.assertTrue(CivicAccess.allowed(h.getLevel(), pos, member) && !CivicAccess.allowed(h.getLevel(), pos, outsider), "Members have access, outsiders do not");
            var menu = net.minecraft.world.inventory.ChestMenu.threeRows(5, member.getInventory(), chest); member.containerMenu = menu;
            c.whitelist.remove(member.getUUID()); menu.clicked(0, 0, ClickType.PICKUP, member);
            h.assertTrue(chest.getItem(0).is(Items.DIAMOND) && menu.getCarried().isEmpty(), "Already-open menu cannot bypass revocation");
            var event = new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(h.getLevel(), pos, h.getLevel().getBlockState(pos), outsider);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event); h.assertTrue(event.isCanceled(), "Outsider break is denied");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
    @GameTest(template = "empty") public static void pendingSaleSurvivesHearthRemoval(GameTestHelper h) {
        var level = h.getLevel(); var d = CivicData.get(level.getServer()); var seller = player(h); var pos = new BlockPos(201000, 64, 200000);
        level.setBlockAndUpdate(pos, CivicContent.HEARTH.get().defaultBlockState()); var c = claim(d, seller.getUUID(), pos, System.currentTimeMillis()); c.buyer = new CivicData.Owner(UUID.randomUUID(), false); c.escrow = 400; c.handoverAt = c.lastUpdate + CivicData.Claim.MOVE_MILLIS;
        try {
            level.removeBlock(pos, false);
            h.assertTrue(d.claims.get(c.at) == c && c.escrow == 400 && c.buyer != null, "Physical removal cannot release escrow or erase pending claim");
            level.setBlockAndUpdate(pos, CivicContent.HEARTH.get().defaultBlockState());
            h.assertTrue(CivicService.claim(d, c.at) == c, "A replacement hearth reconnects to the original obligation");
            c.buyer = null; c.energy = 200 * COAL + COAL / 2; level.removeBlock(pos, false);
            h.assertTrue(!d.claims.containsKey(c.at) && level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(2), e -> e.getItem().is(KilnContent.MINERAL_COAL.get())).stream().mapToInt(e -> e.getItem().getCount()).sum() == 200,
                    "Outside a sale, breaking the hearth drops its whole Coal and gives up the ground");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
    @GameTest(template = "empty") public static void ghostSelectionAndStorageAreSeparate(GameTestHelper h) {
        var p=player(h); var d=CivicData.get(p.server); var pos=new BlockPos(200128,64,200000); var level=h.getLevel();
        level.setBlockAndUpdate(pos,CivicContent.SHOP.get().defaultBlockState()); CivicService.placedShop(level,pos,p); var at=CivicService.address(level,pos); var s=d.shops.get(at); p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        try {
            var m=new CivicMenu(8,p,at); m.setCarried(new ItemStack(Items.DIAMOND,3)); m.clicked(27,0,ClickType.PICKUP,p);
            h.assertTrue(s.template.is(Items.DIAMOND) && m.getCarried().getCount()==3 && s.count(s.template)==0,"Selector copies exactly one template without consuming cursor or adding stock");
            m.setCarried(ItemStack.EMPTY); m.clicked(27,0,ClickType.QUICK_MOVE,p); m.clicked(27,0,ClickType.SWAP,p); m.clicked(27,0,ClickType.PICKUP_ALL,p);
            h.assertTrue(m.getCarried().isEmpty() && s.template.is(Items.DIAMOND),"Ghost cannot be extracted by inventory click variants");
            p.getInventory().setItem(0,KilnContent.MINERAL_COAL.toStack(8)); m.clicked(56,0,ClickType.QUICK_MOVE,p);
            h.assertTrue(s.count(s.payment)==8 && p.getInventory().getItem(0).isEmpty(),"Real shared storage supports shift-click");
            s.owner=new CivicData.Owner(UUID.randomUUID(),false); m.clicked(0,0,ClickType.PICKUP,p); m.setCarried(Items.STONE.getDefaultInstance()); m.clicked(28,0,ClickType.PICKUP,p);
            h.assertTrue(s.count(s.payment)==8 && s.payment.is(KilnContent.MINERAL_COAL.get()),"Revoked access blocks storage and offer editing");
            m.setCarried(ItemStack.EMPTY); p.getInventory().setItem(0,new ItemStack(Items.DIAMOND,2)); int old=s.revision; s.revision++;
            m.action(10,old); h.assertTrue(s.count(s.payment)==8,"Stale offer revision cannot trade");
            m.action(10,s.revision); h.assertTrue(s.count(s.payment)==7 && s.count(s.template)==1,"Reviewed current offer trades");
        } finally {d.shops.remove(at);} h.succeed();
    }
    @GameTest(template = "empty") public static void whitelistAndBarterStorageSurviveSave(GameTestHelper h) {
        var d=new CivicData(); var owner=UUID.randomUUID(); var friend=UUID.randomUUID(); var c=claim(d,owner,BlockPos.ZERO,1000000); c.whitelist.put(friend,"Friend");
        var s=new CivicData.Shop(); s.at=c.at; s.owner=c.owner; s.template=Items.IRON_PICKAXE.getDefaultInstance(); s.template.setDamageValue(12); s.payment=Items.DIAMOND.getDefaultInstance(); s.price=4;
        s.inventory.set(0,s.template.copy()); put(s,1,Items.DIAMOND,16); d.shops.put(s.at,s);
        var restored=CivicData.load(d.save(new CompoundTag(),h.getLevel().registryAccess()),h.getLevel().registryAccess()); var copy=restored.shops.get(s.at);
        h.assertTrue(copy.template.getDamageValue()==12 && copy.count(copy.template)==1 && copy.count(copy.payment)==16 && copy.price==4,"Templates, components and shared stock persist");
        h.assertTrue(restored.canUse(restored.claims.get(c.at),friend),"Whitelist persists"); h.succeed();
    }
    @GameTest(template = "empty") public static void hoppersCannotMoveStockAcrossClaimBoundaries(GameTestHelper h) {
        var level = h.getLevel(); var d = CivicData.get(level.getServer()); var pos = new BlockPos(202000, 64, 200000);
        var c = claim(d, UUID.randomUUID(), pos, System.currentTimeMillis());
        var hopperPos = pos.offset(-33, 0, 0); var chestPos = hopperPos.east();
        try {
            var state = Blocks.HOPPER.defaultBlockState().setValue(net.minecraft.world.level.block.HopperBlock.FACING, net.minecraft.core.Direction.EAST);
            level.setBlockAndUpdate(hopperPos, state); level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
            var hopper = (net.minecraft.world.level.block.entity.HopperBlockEntity)level.getBlockEntity(hopperPos);
            var chest = (net.minecraft.world.Container)level.getBlockEntity(chestPos);
            chest.clearContent(); hopper.clearContent(); hopper.setCooldown(0); hopper.setItem(0, Items.DIAMOND.getDefaultInstance());
            net.minecraft.world.level.block.entity.HopperBlockEntity.pushItemsTick(level, hopperPos, state, hopper);
            h.assertTrue(hopper.getItem(0).is(Items.DIAMOND) && chest.isEmpty(), "Outside hopper cannot inject into protected storage");
            d.claims.remove(c.at); d.rebuildIndex();
            hopper.setCooldown(0);
            net.minecraft.world.level.block.entity.HopperBlockEntity.pushItemsTick(level, hopperPos, state, hopper);
            h.assertTrue(hopper.isEmpty() && chest.getItem(0).is(Items.DIAMOND), "Ordinary unclaimed automation still works");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
    @GameTest(template = "empty") public static void paidRefundCanOnlyBeCollectedByRecipient(GameTestHelper h) {
        var d = new CivicData(); var buyer = player(h); var stranger = player(h); var at = new CivicData.Address("minecraft:overworld", BlockPos.ZERO);
        d.parcel(at, new CivicData.Owner(buyer.getUUID(), false), 40);
        h.assertTrue(d.collect(at, stranger) == 0, "Other players cannot take a refund");
        h.assertTrue(d.collect(at, buyer) == 32 && d.collect(at, buyer) == 8 && d.collect(at, buyer) == 0, "Collection debits physical reserved stock once");
        h.assertTrue(CivicItems.count(buyer, KilnContent.MINERAL_COAL.toStack()) == 40 && d.parcels.isEmpty(), "No duplicated or lost refund"); h.succeed();
    }
    @GameTest(template = "empty") public static void bucketAndDispenserCannotPlaceAcrossClaimEdge(GameTestHelper h) {
        var level = h.getLevel(); var d = CivicData.get(level.getServer()); var outsider = player(h);
        var pos = new BlockPos(203000, 64, 200000); var c = claim(d, UUID.randomUUID(), pos, System.currentTimeMillis());
        var source = pos.offset(-33, 0, 0); var target = source.east();
        try {
            h.assertTrue(!outsider.mayUseItemAt(target, net.minecraft.core.Direction.EAST, Items.WATER_BUCKET.getDefaultInstance()), "Direct bucket destination checks claim access");
            var state = Blocks.DISPENSER.defaultBlockState().setValue(net.minecraft.world.level.block.DispenserBlock.FACING, net.minecraft.core.Direction.EAST);
            level.setBlockAndUpdate(source, state); level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            var inventory = (net.minecraft.world.Container)level.getBlockEntity(source); inventory.setItem(0, Items.WATER_BUCKET.getDefaultInstance());
            state.tick(level, source, level.random);
            h.assertTrue(level.getBlockState(target).isAir() && inventory.getItem(0).is(Items.WATER_BUCKET), "Dispenser cannot bypass claim with a bucket");
            d.claims.remove(c.at); d.rebuildIndex(); state.tick(level, source, level.random);
            h.assertTrue(level.getFluidState(target).is(net.minecraft.tags.FluidTags.WATER) && inventory.getItem(0).is(Items.BUCKET), "Unclaimed dispenser retains normal bucket behavior");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
    @GameTest(template = "empty") public static void outsidersPeelNoTanbarkInsideAClaim(GameTestHelper h) {
        var level = h.getLevel(); var d = CivicData.get(level.getServer()); var outsider = player(h);
        var pos = new BlockPos(205000, 64, 200000); var c = claim(d, UUID.randomUUID(), pos, System.currentTimeMillis());
        try {
            level.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState()); outsider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            Items.IRON_AXE.useOn(new net.minecraft.world.item.context.UseOnContext(outsider, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.UP, pos, false)));
            var bark = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(2), e -> e.getItem().is(WorkshopContent.TANBARK.get()));
            h.assertTrue(level.getBlockState(pos).is(Blocks.OAK_LOG) && bark.isEmpty(), "A strip the claim refuses peels no Tanbark");
        } finally { d.claims.remove(c.at); d.rebuildIndex(); level.removeBlock(pos, false); }
        h.succeed();
    }
    @GameTest(template = "empty") public static void feedingAndTakingConserveCoal(GameTestHelper h) {
        var d = new CivicData(); var owner = player(h); var friend = player(h); var outsider = player(h); long now = System.currentTimeMillis();
        var c = claim(d, owner.getUUID(), BlockPos.ZERO, now); c.energy = COAL * 10 + COAL / 2; c.whitelist.put(friend.getUUID(), "friend");
        var held = KilnContent.MINERAL_COAL.toStack(8); CivicService.feed(d, c, owner, held, now);
        h.assertTrue(c.energy == COAL * 18 + COAL / 2 && held.isEmpty(), "Feeding adds the held Coal and keeps the burning fraction");
        held = KilnContent.MINERAL_COAL.toStack(8); CivicService.feed(d, c, outsider, held, now);
        h.assertTrue(c.energy == COAL * 18 + COAL / 2 && held.getCount() == 8, "Outsiders cannot feed a burning hearth");
        CivicService.take(d, c, outsider, now); h.assertTrue(c.energy == COAL * 18 + COAL / 2, "Outsiders cannot take Coal");
        CivicService.take(d, c, friend, now);
        h.assertTrue(CivicItems.count(friend, KilnContent.MINERAL_COAL.toStack()) == 18 && c.energy == COAL / 2, "The whitelist takes whole Coal, leaving the burning fraction");
        c.energy = CivicService.MAX_RESERVE * COAL - COAL; held = KilnContent.MINERAL_COAL.toStack(8); CivicService.feed(d, c, owner, held, now);
        h.assertTrue(c.energy == CivicService.MAX_RESERVE * COAL && held.getCount() == 7, "The bays take only what they have room for");
        c.energy = 0; held = KilnContent.MINERAL_COAL.toStack(4); CivicService.feed(d, c, outsider, held, now);
        h.assertTrue(c.owner.id().equals(outsider.getUUID()) && c.whitelist.isEmpty() && c.energy == 4 * COAL && c.protectsFrom == now + CivicData.Claim.PROTECT_DELAY_MILLIS, "Anyone may light a cold hearth and claim its ground anew");
        c.tier = 0; c.energy = 0; held = KilnContent.MINERAL_COAL.toStack(4); CivicService.feed(d, c, owner, held, now);
        h.assertTrue(c.energy == 0 && held.getCount() == 4, "An unbuilt hearth cannot be lit"); h.succeed();
    }
    /** A survival player builds a Hearth stage by stage in the world, lights it, raises it and takes its outer bay apart. */
    @GameTest(template = "empty", batch = "hearth", timeoutTicks = 400) public static void aHearthGrowsByItsStages(GameTestHelper h) {
        var l = h.getLevel(); var at = h.absolutePos(new BlockPos(8, 67, 8)); var d = CivicData.get(l.getServer()); var model = MachineModel.HEARTH;
        var p = player(h); p.setPos(at.getX() + .5, at.getY(), at.getZ() - 2.5);
        for (var cell : model.cells) { var q = ModeledMachine.position(at, net.minecraft.core.Direction.NORTH, cell); l.getChunkAt(q); l.setBlockAndUpdate(q, Blocks.AIR.defaultBlockState()); }
        l.setBlockAndUpdate(at, CivicContent.HEARTH.get().defaultBlockState());
        var hearth = (HearthBlockEntity)l.getBlockEntity(at); var c = CivicService.claim(d, CivicService.address(l, at));
        long[] before = new long[1];
        var outer = model.cells.stream().filter(cell -> cell.pieces().keySet().equals(java.util.Set.of(7))).findFirst().orElseThrow();
        h.startSequence().thenExecute(() -> {
            var bricks = new ItemStack(Items.BRICKS, 8);
            h.assertTrue(!ModeledMachine.build(hearth, p, bricks) && bricks.getCount() == 8, "Stage II cannot start before stage I stands");
            for (var stack : java.util.List.of(new ItemStack(Items.COBBLESTONE, 14), new ItemStack(Items.OAK_PLANKS, 6))) ModeledMachine.build(hearth, p, stack);
            h.assertTrue(model.stage(hearth.build().sections) == 1, "Stage I stands from stone and planks");
        }).thenIdle(2).thenExecute(() -> {
            h.assertTrue(c.tier == 1 && c.energy == 0 && !hearth.working(), "A built, unlit hearth holds tier I ground but does not burn");
            for (int i = 0; i < 4; i++) CivicService.feed(d, c, p, KilnContent.MINERAL_COAL.toStack(64), System.currentTimeMillis());
            h.assertTrue(c.coal() == 256 && d.owns(c.owner, p.getUUID()), "Feeding lights the hearth for its feeder");
        }).thenIdle(21).thenExecute(() -> {
            h.assertTrue(hearth.working() && hearth.fill() == 3 && l.getBlockState(at).getLightEmission() == 15, "The fire burns, lights the ground and its heap shows the reserve");
            for (var stack : java.util.List.of(new ItemStack(Items.BRICKS, 18), new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.OAK_PLANKS, 6))) ModeledMachine.build(hearth, p, stack);
            h.assertTrue(model.stage(hearth.build().sections) == 2, "Stage II stands from brick, iron and planks");
            before[0] = c.energy;
        }).thenIdle(2).thenExecute(() -> {
            long spent = before[0] - c.energy;
            h.assertTrue(c.tier == 2 && spent >= 96 * COAL && spent < 96 * COAL + 4 * 10_000, "Rising draws the warm-up from the reserve: " + spent);
            before[0] = c.energy; l.destroyBlock(ModeledMachine.position(at, net.minecraft.core.Direction.NORTH, outer), false);
            h.assertTrue(model.stage(hearth.build().sections) == 1, "Breaking the second bay takes stage II down to stage I");
        }).thenIdle(2).thenExecute(() -> {
            h.assertTrue(c.tier == 1 && before[0] - c.energy < 4 * 10_000, "Stepping down costs no Coal");
            l.removeBlock(at, false); d.claims.remove(c.at); d.rebuildIndex();
        }).thenSucceed();
    }
    @GameTest(template = "empty") public static void hearthStagesSetTheTierWithAWarmUp(GameTestHelper h) {
        var d = new CivicData(); long now = System.currentTimeMillis(); var c = claim(d, UUID.randomUUID(), BlockPos.ZERO, now); c.energy = 800 * COAL;
        CivicService.follow(d, c, 3, now);
        h.assertTrue(c.tier == 3 && c.rate() == 16 && c.energy == 416 * COAL && c.contains(new BlockPos(127, 31, 127)) && !c.contains(new BlockPos(128, 32, 128)), "Rising warms the new stage with 24 hours of its upkeep");
        CivicService.follow(d, c, 1, now);
        h.assertTrue(c.tier == 1 && c.energy == 416 * COAL, "Taking the outer stages apart steps down at once and costs no Coal");
        claim(d, UUID.randomUUID(), new BlockPos(80, 0, 0), now);
        h.assertTrue(!CivicService.follow(d, c, 3, now).isEmpty() && c.tier == 1 && c.energy == 416 * COAL, "A rise over a burning neighbour waits and charges nothing");
        c.energy = 96 * COAL; d.claims.values().removeIf(other -> other != c); d.rebuildIndex();
        h.assertTrue(!CivicService.follow(d, c, 2, now).isEmpty() && c.tier == 1 && c.energy == 96 * COAL, "A warm-up that would empty the reserve waits");
        c.energy = 97 * COAL; CivicService.follow(d, c, 2, now); h.assertTrue(c.tier == 2 && c.energy == COAL, "Once the reserve covers it, the hearth rises");
        c.energy = 0; CivicService.follow(d, c, 3, now); h.assertTrue(c.tier == 3 && c.energy == 0, "A cold hearth rises without a warm-up");
        var restored = CivicData.load(d.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(restored.claims.get(c.at).tier == 3, "Tier persists"); h.succeed();
    }
    @GameTest(template = "empty") public static void legacyGroupsBecomePersonalWhitelists(GameTestHelper h) {
        var d = new CivicData(); var group = UUID.randomUUID(); var leader = UUID.randomUUID(); var member = UUID.randomUUID();
        var c = claim(d, group, BlockPos.ZERO, 1000000); c.owner = new CivicData.Owner(group, true);
        var root = d.save(new CompoundTag(), h.getLevel().registryAccess());
        var g = new CompoundTag(); g.putUUID("id", group); g.putUUID("leader", leader);
        var members = new net.minecraft.nbt.ListTag(); members.add(net.minecraft.nbt.NbtUtils.createUUID(leader)); members.add(net.minecraft.nbt.NbtUtils.createUUID(member)); g.put("members", members);
        var groups = new net.minecraft.nbt.ListTag(); groups.add(g); root.put("groups", groups);
        var restored = CivicData.load(root, h.getLevel().registryAccess()); var copy = restored.claims.get(c.at);
        h.assertTrue(restored.owns(copy.owner, leader) && restored.canUse(copy, member) && !copy.owner.group(), "Leader owns and former members retain per-claim access");
        h.assertTrue(copy.tier == 1 && copy.coal() == 200, "Tier and reserve preserved");
        h.assertTrue(!restored.save(new CompoundTag(), h.getLevel().registryAccess()).contains("groups"), "New save contains no formal groups"); h.succeed();
    }
    @GameTest(template = "empty") public static void aPurchaseIsPaidWholeOrNotAtAll(GameTestHelper h) {
        var d = new CivicData(); var buyer = player(h); long now = System.currentTimeMillis(); var c = claim(d, UUID.randomUUID(), BlockPos.ZERO, now); c.forSale = true;
        int price = c.price(); h.assertTrue(price == 1000, "The price is five times the stored Coal when that exceeds a week of upkeep");
        for (int i = 0; i < 31; i++) buyer.getInventory().setItem(i, KilnContent.MINERAL_COAL.toStack(32));
        CivicService.buy(d, c, buyer, now, price);
        h.assertTrue(c.buyer == null && d.parcels.isEmpty() && CivicItems.count(buyer, KilnContent.MINERAL_COAL.toStack()) == 992, "A short payment takes nothing and reserves nothing");
        buyer.getInventory().setItem(31, KilnContent.MINERAL_COAL.toStack(8));
        CivicService.buy(d, c, buyer, now, price);
        h.assertTrue(c.buyer != null && c.escrow == price && CivicItems.count(buyer, KilnContent.MINERAL_COAL.toStack()) == 0, "The whole price is taken once"); h.succeed();
    }
    @GameTest(template = "empty") public static void barterRequiresMatchingComponents(GameTestHelper h) {
        var d=new CivicData(); var p=player(h); var s=new CivicData.Shop(); s.template=Items.IRON_PICKAXE.getDefaultInstance(); s.template.setDamageValue(12); put(s,0,KilnContent.MINERAL_COAL.get(),2);
        p.getInventory().setItem(0,Items.IRON_PICKAXE.getDefaultInstance()); CivicService.trade(d,s,p);
        h.assertTrue(s.count(s.payment)==2,"Different durability does not match the requested tool");
        p.getInventory().setItem(0,s.template.copy()); CivicService.trade(d,s,p);
        h.assertTrue(s.count(s.template)==1 && s.count(s.payment)==1,"Exact component match trades and preserves the tool"); h.succeed();
    }
    @GameTest(template = "empty") public static void legacyShopMigrationPreservesDirectionAndOverflow(GameTestHelper h) {
        var owner=new CivicData.Owner(UUID.randomUUID(),false); var at=new CivicData.Address("minecraft:overworld",BlockPos.ZERO);
        var t=new CompoundTag(); t.put("at",at.save()); t.put("owner",owner.save()); t.put("template",Items.WHEAT.getDefaultInstance().save(h.getLevel().registryAccess())); t.putInt("amount",4); t.putInt("price",2); t.putInt("stock",864); t.putInt("coal",288); t.putBoolean("buying",false);
        var ss=new net.minecraft.nbt.ListTag(); ss.add(t); var root=new CompoundTag(); root.put("shops",ss);
        var d=CivicData.load(root,h.getLevel().registryAccess()); var s=d.shops.get(at);
        h.assertTrue(s.template.is(KilnContent.MINERAL_COAL.get()) && s.amount==2 && s.payment.is(Items.WHEAT) && s.price==4,"Legacy sell direction survives as receive coal/pay wheat");
        h.assertTrue(s.count(s.payment)==864 && d.availableCoal(at,owner.id())==288,"Overflow coal remains collectible locally");
        var restored=CivicData.load(d.save(new CompoundTag(),h.getLevel().registryAccess()),h.getLevel().registryAccess());
        h.assertTrue(restored.availableCoal(at,owner.id())==288 && restored.shops.get(at).count(s.payment)==864,"Migration cannot duplicate stock on next load"); h.succeed();
    }
    @GameTest(template="empty") public static void typedQuantitiesSetExactMultiStackBatches(GameTestHelper h) {
        var p=player(h); var d=CivicData.get(p.server); var pos=new BlockPos(220000,64,200000); var level=h.getLevel();
        level.setBlockAndUpdate(pos,CivicContent.SHOP.get().defaultBlockState()); CivicService.placedShop(level,pos,p); var at=CivicService.address(level,pos); var s=d.shops.get(at); p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        try {
            s.template=Items.WHEAT.getDefaultInstance(); var menu=new CivicMenu(18,p,at);
            menu.quantities(65,3,s.revision); h.assertTrue(s.amount==65 && s.price==3,"Text quantities set the exact batch, including multiple stacks");
            menu.quantities(0,9,s.revision); menu.quantities(1,10000,s.revision); menu.quantities(2,4,s.revision-1);
            h.assertTrue(s.amount==65 && s.price==3,"Invalid and stale edits leave both values intact");
            put(s,0,KilnContent.MINERAL_COAL.get(),9); for(int i=0;i<5;i++) p.getInventory().setItem(i,new ItemStack(Items.WHEAT,i==4?2:32));
            CivicService.trade(d,s,p); CivicService.trade(d,s,p); CivicService.trade(d,s,p);
            h.assertTrue(s.count(s.template)==130 && s.count(s.payment)==3 && CivicItems.count(p,s.payment)==6,"Each click exchanges exactly 65 for 3; an incomplete third batch does nothing");
            s.owner=new CivicData.Owner(UUID.randomUUID(),false); menu.quantities(1,1,s.revision);
            h.assertTrue(s.amount==65 && s.price==3,"Customers cannot edit quantities");
        } finally {d.shops.remove(at);} h.succeed();
    }

    @GameTest(template = "empty") public static void whitelistRemovalStopsOpenChestVehicleMenus(GameTestHelper h) {
        var level = h.getLevel(); var d = CivicData.get(level.getServer()); var leader = player(h); var member = player(h);
        var pos = new BlockPos(204000, 64, 200000); var c = claim(d, leader.getUUID(), pos, System.currentTimeMillis());
        try {
            var cart = new net.minecraft.world.entity.vehicle.MinecartChest(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5);
            var boat = new net.minecraft.world.entity.vehicle.ChestBoat(net.minecraft.world.entity.EntityType.CHEST_BOAT, level); boat.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
            var funnel = new net.minecraft.world.entity.vehicle.MinecartHopper(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5);
            for (net.minecraft.world.Container vehicle : new net.minecraft.world.Container[]{cart, boat, funnel}) {
                c.whitelist.put(member.getUUID(), "member"); vehicle.setItem(0, Items.DIAMOND.getDefaultInstance());
                var menu = vehicle == funnel ? new net.minecraft.world.inventory.HopperMenu(5, member.getInventory(), vehicle) : net.minecraft.world.inventory.ChestMenu.threeRows(5, member.getInventory(), vehicle);
                member.containerMenu = menu; menu.clicked(0, 0, ClickType.PICKUP, member);
                h.assertTrue(vehicle.getItem(0).isEmpty() && menu.getCarried().is(Items.DIAMOND), "A member takes from a chest vehicle inside the claim: " + vehicle);
                menu.clicked(0, 0, ClickType.PICKUP, member);
                c.whitelist.remove(member.getUUID()); menu.clicked(0, 0, ClickType.PICKUP, member); menu.clicked(0, 0, ClickType.QUICK_MOVE, member);
                h.assertTrue(vehicle.getItem(0).is(Items.DIAMOND) && vehicle.getItem(0).getCount() == 1 && menu.getCarried().isEmpty() && member.getInventory().countItem(Items.DIAMOND) == 0, "An already-open chest vehicle menu cannot bypass revocation: " + vehicle);
            }
        } finally { d.claims.remove(c.at); d.rebuildIndex(); }
        h.succeed();
    }
}
