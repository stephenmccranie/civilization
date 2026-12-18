package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Hearth's controller, its forged fire basket: Coal in either hand feeds it, construction material builds its open
 * stage, and an empty hand opens its menu to anyone. Its claim decides who may do what, so its clicks are public.
 */
public final class HearthBlock extends Block implements EntityBlock, ModeledBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public HearthBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CivicBlock.FACING, Direction.NORTH).setValue(LIT, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(CivicBlock.FACING, LIT); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(CivicBlock.FACING, context.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(CivicBlock.FACING, rotation.rotate(state.getValue(CivicBlock.FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(CivicBlock.FACING))); }
    @Override public MachineModel model() { return MachineModel.HEARTH; }
    /** Like the model's other cells, the controller hides none of its neighbours' faces and passes light through. */
    @Override protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HearthBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (type != CivicContent.HEARTH_ENTITY.get()) return null;
        BlockEntityTicker<HearthBlockEntity> ticker = level.isClientSide ? HearthBlockEntity::fire : HearthBlockEntity::tick;
        @SuppressWarnings("unchecked") var cast = (BlockEntityTicker<T>)ticker;
        return cast;
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(KilnContent.MINERAL_COAL.get())) {
            if (level instanceof ServerLevel server && player instanceof ServerPlayer p) {
                var d = CivicData.get(server.getServer()); int before = stack.getCount();
                p.displayClientMessage(Component.literal(CivicService.feed(d, CivicService.claim(d, CivicService.address(server, pos)), p, stack, System.currentTimeMillis())), true);
                if (stack.getCount() < before) level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, .4f, .8f);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        var hearth = ModeledMachine.of(level.getBlockEntity(pos));
        var held = hearth == null ? ItemStack.EMPTY : ModeledMachine.material(hearth, player, stack);
        if (held.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) ModeledMachine.build(hearth, player, held);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof HearthBlockEntity hearth) HearthMenu.open(p, hearth);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (level instanceof ServerLevel server && !state.is(next.getBlock())) {
            if (level.getBlockEntity(pos) instanceof HearthBlockEntity hearth) ModeledMachine.dismantle(hearth);
            CivicService.removed(server, pos);
        }
        super.onRemove(state, level, pos, next, moving);
    }
    @Override public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext context, java.util.List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(Component.literal("Claims land while it burns Coal: 64, 128 or 256 blocks wide by stage").withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(Component.literal("Place for the build guide; feed it Coal to light it").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
    /** The fire crackles and spits embers. */
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        if (random.nextInt(10) == 0) level.playLocalSound(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, .5f + random.nextFloat(), random.nextFloat() * .7f + .6f, false);
        if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.LAVA, pos.getX() + .5, pos.getY() + .4, pos.getZ() + .5, 0, 0, 0);
    }
}
