package dev.civilization;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = "civilization")
public final class CivicProtection {
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void interact(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        // A click on a machine's cell acts on its controller, so the controller's claim decides.
        var pos = e.getPos(); var state = level.getBlockState(pos);
        if (state.getBlock() instanceof MachinePartBlock part) { pos = part.controller(pos, state); state = level.getBlockState(pos); }
        var block = state.getBlock();
        if (block instanceof CivicBlock) {
            e.setCanceled(true); e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getEntity() instanceof ServerPlayer player && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND)
                CivicMenu.open(player, CivicService.address(level, pos));
        } else if (block instanceof HearthBlock) {
            // The hearth is public: it decides itself who may feed, build, take or buy.
        } else if (block instanceof ArenaBlock) {
            // Public enrollment/wager access; material construction still checks claim rights.
            if (!CivicAccess.allowed(level,e.getPos(),e.getEntity())) {
                e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
                if(e.getEntity() instanceof ServerPlayer player&&e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)ArenaMenu.open(player,e.getPos());
            }
        } else if (!CivicAccess.allowed(level, pos, e.getEntity())) {
            e.setCanceled(true); e.setCancellationResult(InteractionResult.FAIL);
            e.getEntity().displayClientMessage(Component.literal("This land is protected."), true);
        }
    }
    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent e) {
        if (e.getLevel() instanceof ServerLevel level && !CivicAccess.allowed(level, e.getPos(), e.getPlayer())) e.setCanceled(true);
        if(e.getLevel() instanceof ServerLevel level&&e.getState().getBlock() instanceof AssemblyBenchBlock&&!AssemblyBenchBlock.allowed(level,e.getPos(),e.getState(),e.getPlayer()))e.setCanceled(true);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void placing(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var player = e.getEntity() instanceof Player p ? p : null;
        if (!CivicAccess.allowed(level, e.getPos(), player)) e.setCanceled(true);
        if (e instanceof BlockEvent.EntityMultiPlaceEvent multiple)
            for (var snapshot : multiple.getReplacedBlockSnapshots()) if (!CivicAccess.allowed(level, snapshot.getPos(), player)) e.setCanceled(true);
    }
    @SubscribeEvent public static void tool(BlockEvent.BlockToolModificationEvent e) {
        if (e.getLevel() instanceof ServerLevel level && !CivicAccess.allowed(level, e.getPos(), e.getPlayer())) e.setCanceled(true);
    }
    @SubscribeEvent public static void trample(BlockEvent.FarmlandTrampleEvent e) {
        if (e.getLevel() instanceof ServerLevel level && !CivicAccess.allowed(level, e.getPos(), e.getEntity() instanceof Player p ? p : null)) e.setCanceled(true);
    }
    @SubscribeEvent public static void fluidBlock(BlockEvent.FluidPlaceBlockEvent e) {
        if (e.getLevel() instanceof ServerLevel level && !CivicAccess.boundary(level, e.getLiquidPos(), e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate e) {
        e.getAffectedBlocks().removeIf(pos -> CivicAccess.claim(e.getLevel(), pos) != null);
        e.getAffectedBlocks().removeIf(pos->{var state=e.getLevel().getBlockState(pos);return state.getBlock() instanceof AssemblyBenchBlock&&state.getValue(AssemblyBenchBlock.WIDE)&&CivicAccess.claim(e.getLevel(),AssemblyBenchBlock.other(pos,state))!=null;});
        e.getAffectedEntities().removeIf(entity -> CivicAccess.claim(e.getLevel(), entity.blockPosition()) != null);
    }
    @SubscribeEvent public static void piston(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var resolver = e.getStructureHelper(); if (resolver == null || !resolver.resolve()) return;
        var direction = e.getPistonMoveType().isExtend ? e.getDirection() : e.getDirection().getOpposite();
        if (!CivicAccess.boundary(level, e.getPos(), e.getFaceOffsetPos())) { e.setCanceled(true); return; }
        for (var pos : resolver.getToPush()) if (!CivicAccess.boundary(level, e.getPos(), pos) || !CivicAccess.boundary(level, pos, pos.relative(direction))) e.setCanceled(true);
        for (var pos : resolver.getToDestroy()) if (!CivicAccess.boundary(level, e.getPos(), pos)) e.setCanceled(true);
    }
    // Harm between players is decided once, by SafeZone.mayHurt; claims guard every other entity.
    @SubscribeEvent public static void attack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) {
        if (!(e.getTarget() instanceof Player) && !CivicAccess.allowed(e.getEntity().level(), e.getTarget().blockPosition(), e.getEntity())) e.setCanceled(true);
    }
    // A loot bag decides for itself who may open it, wherever it lies.
    @SubscribeEvent public static void interactEntity(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof LootBagEntity) && !CivicAccess.allowed(e.getLevel(), e.getTarget().blockPosition(), e.getEntity())) e.setCanceled(true);
    }
    @SubscribeEvent public static void preciseEntity(PlayerInteractEvent.EntityInteractSpecific e) {
        if (!(e.getTarget() instanceof LootBagEntity) && !CivicAccess.allowed(e.getLevel(), e.getTarget().blockPosition(), e.getEntity())) e.setCanceled(true);
    }
    @SubscribeEvent public static void damage(net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent e) {
        if (!(e.getEntity() instanceof Player) && e.getSource().getEntity() instanceof Player player
                && !CivicAccess.allowed(e.getEntity().level(), e.getEntity().blockPosition(), player)) e.setInvulnerable(true);
    }
    @SubscribeEvent public static void grief(net.neoforged.neoforge.event.entity.EntityMobGriefingEvent e) {
        // Include adjacent targets (doors, crops and blocks reached by a mob standing just outside).
        var pos = e.getEntity().blockPosition(); var level = e.getEntity().level();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if (CivicAccess.claim(level, pos.offset(x, 0, z)) != null) { e.setCanGrief(false); return; }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 0) return;
        var data = CivicData.get(e.getServer()); long now = System.currentTimeMillis();
        for (var c : data.claims.values()) if (c.energy > 0 || c.buyer != null) data.settle(c, now);
    }
}
