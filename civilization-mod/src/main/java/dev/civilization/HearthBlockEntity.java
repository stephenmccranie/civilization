package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A Hearth's controller. Its whole stages are its claim's tier, which the claim follows each second while the hearth is
 * loaded; the claim, in the civic saved data, owns the reserve and the ground. The fire is lit while the claim burns,
 * the coal heap shows the reserve in five levels, and the burn warms the masonry at the Coal it spends.
 */
public final class HearthBlockEntity extends BlockEntity implements ModeledController {
    /** Levels of the coal heap, `fill_0` to `fill_4` in each bay. */
    public static final int LEVELS = 5;
    /** Height of the chimney's top above the controller at each tier, and the chance per tick that it puffs. The flue
     *  stands 0.625 blocks behind the controller's centre at every stage. */
    private static final double[] TOP = {0, 3.95, 6.6, 9.2}, PUFF = {0, .2, .45, .9};
    private final ModeledBuild build = new ModeledBuild();
    /** The claim's tier and the heap's level, as clients draw them. */
    private int tier, fill;
    /** Why the newest whole stage does not burn yet, or empty. */
    private String waiting = "";
    /** Sections changed: follow the claim on the next tick rather than at the next second. */
    private boolean due = true;

    public HearthBlockEntity(BlockPos pos, BlockState state) { super(CivicContent.HEARTH_ENTITY.get(), pos, state); }
    @Override public MachineModel model() { return MachineModel.HEARTH; }
    @Override public ModeledBuild build() { return build; }
    @Override public Direction front() { return getBlockState().getValue(CivicBlock.FACING); }
    @Override public boolean stillValid(Player player) { return !isRemoved() && Container.stillValidBlockEntity(this, player); }
    @Override public boolean working() { return getBlockState().getValue(HearthBlock.LIT); }
    @Override public int fill() { return fill; }
    @Override public void sectionsChanged() { due = true; }
    public String waiting() { return waiting; }

    public static void tick(Level level, BlockPos pos, BlockState state, HearthBlockEntity hearth) {
        if (!hearth.due && Math.floorMod(level.getGameTime() + pos.asLong(), 20) != 0) return;
        hearth.due = false;
        ModeledMachine.reconcile(hearth);
        hearth.follow((ServerLevel)level);
        if (hearth.working()) ThermalField.fuel(level, pos, CivicData.Claim.UPKEEP[hearth.tier] * ThermalRules.COAL_WASTE_HEAT / 3600);
    }
    private void follow(ServerLevel level) {
        var d = CivicData.get(level.getServer());
        var c = CivicService.claim(d, CivicService.address(level, worldPosition));
        waiting = CivicService.follow(d, c, model().stage(build.sections), System.currentTimeMillis());
        boolean lit = c.tier > 0 && c.energy > 0;
        int heap = (int)Math.min(LEVELS, (c.energy * LEVELS + CivicService.MAX_RESERVE * CivicData.Claim.COAL - 1) / (CivicService.MAX_RESERVE * CivicData.Claim.COAL));
        if (lit != working()) level.setBlock(worldPosition, getBlockState().setValue(HearthBlock.LIT, lit), 3);
        if (c.tier != tier || heap != fill) {
            tier = c.tier; fill = heap; setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }
    /** While the fire burns, flames lick the basket and smoke rises from the chimney's top, both growing with each tier; smoke is seen as far as the hearth is loaded. */
    public static void fire(Level level, BlockPos pos, BlockState state, HearthBlockEntity hearth) {
        var random = level.random;
        if (!state.getValue(HearthBlock.LIT)) return;
        for (int i = hearth.tier; i > 0; i--) if (random.nextBoolean())
            level.addParticle(ParticleTypes.FLAME, pos.getX() + .3 + random.nextDouble() * .4, pos.getY() + .3 + random.nextDouble() * .2, pos.getZ() + .3 + random.nextDouble() * .4, 0, .02, 0);
        if (random.nextDouble() >= PUFF[hearth.tier]) return;
        var back = hearth.front().getOpposite();
        level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true,
                pos.getX() + .5 + back.getStepX() * .625 + (random.nextDouble() - .5) * .5, pos.getY() + TOP[hearth.tier],
                pos.getZ() + .5 + back.getStepZ() * .625 + (random.nextDouble() - .5) * .5, 0, .07, 0);
    }

    /** Clients draw the hearth from its built sections, tier and heap, so they receive those and nothing else. */
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        var tag = new CompoundTag(); build.save(tag, lookup); tag.putInt("tier", tier); tag.putInt("fill", fill); return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) { super.saveAdditional(tag, lookup); build.save(tag, lookup); }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        int before = build.sections; build.load(tag, lookup, model());
        tier = Math.clamp(tag.getInt("tier"), 0, CivicData.Claim.UPKEEP.length - 1); fill = Math.clamp(tag.getInt("fill"), 0, LEVELS);
        if (level != null && level.isClientSide && build.sections != before) ModeledMachine.redraw(this);
    }
}
