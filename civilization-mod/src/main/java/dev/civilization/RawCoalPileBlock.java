package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.*;

/** Exact quarter-Coal quantity lives in the blockstate; settled piles never tick. A pile is drawn as a {@link CoalHeap}
 *  of its level, eight raw units each, and stands about as high as it is drawn. */
public final class RawCoalPileBlock extends Block {
    public static final IntegerProperty UNITS=IntegerProperty.create("units",1,64);
    private static final VoxelShape[] SHAPES=new VoxelShape[CoalHeap.LEVELS+1];
    static {for(int i=1;i<=CoalHeap.LEVELS;i++){float h=CoalHeap.PILE[i];SHAPES[i]=Shapes.or(box(2,0,2,14,Math.max(1,h*.5),14),box(5,0,5,11,h,11)).optimize();}}
    public RawCoalPileBlock(){super(BlockBehaviour.Properties.ofFullCopy(Blocks.COAL_BLOCK).strength(-1,3600000).noLootTable().noOcclusion().forceSolidOn().pushReaction(PushReaction.BLOCK));registerDefaultState(stateDefinition.any().setValue(UNITS,1));}
    public static int level(int units){return Math.clamp((units+7)/8,1,CoalHeap.LEVELS);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(UNITS);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPES[level(s.getValue(UNITS))];}
    @Override protected VoxelShape getOcclusionShape(BlockState s,BlockGetter l,BlockPos p){return Shapes.empty();}
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block source,BlockPos from,boolean moving){if(!l.isClientSide&&!supported(l,p))l.scheduleTick(p,this,1);}
    public static boolean supported(Level l,BlockPos p){return Chunks.loaded(l,p.below())&&l.getBlockState(p.below()).isFaceSturdy(l,p.below(),net.minecraft.core.Direction.UP);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){
        if(!supported(l,p)&&LooseCoalEntity.spawn(l,p.getCenter(),s.getValue(UNITS)))l.removeBlock(p,false);
    }
    public static int insert(ServerLevel l,BlockPos p,int offered){
        if(offered<=0||!Chunks.loaded(l,p)||l.isOutsideBuildHeight(p)||!l.getWorldBorder().isWithinBounds(p)||!supported(l,p))return 0;
        var s=l.getBlockState(p);int old=s.is(CoalMiningContent.PILE.get())?s.getValue(UNITS):0;
        if(old==0&&(!s.isAir()||!l.getFluidState(p).isEmpty()))return 0;
        int n=Math.min(64-old,offered);if(n<=0)return 0;
        return l.setBlock(p,CoalMiningContent.PILE.get().defaultBlockState().setValue(UNITS,old+n),3)?n:0;
    }
}
