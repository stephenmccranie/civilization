package dev.civilization;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Everything a player dropped on dying, in one place: taken from, never added to, and gone when its tier's time is up. */
public final class LootBagEntity extends Entity implements MenuProvider, GeoEntity {
    public static final int SLOTS = 54;
    private static final EntityDataAccessor<Integer> TIER = SynchedEntityData.defineId(LootBagEntity.class, EntityDataSerializers.INT);
    private record Ground(ResourceKey<Level> level, Vec3 at) {}
    private static final Map<UUID, Ground> LAST_GROUND = new HashMap<>();

    private final SimpleContainer contents = new SimpleContainer(SLOTS) {
        @Override public void setChanged() { super.setChanged(); settle(System.currentTimeMillis()); }
        @Override public boolean stillValid(Player player) { return opens(player) && player.distanceToSqr(LootBagEntity.this) <= 64; }
    };
    private UUID owner = net.minecraft.Util.NIL_UUID;
    private String ownerName = "";
    private boolean open;
    private long deadline = Long.MAX_VALUE;
    private int experience;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public LootBagEntity(EntityType<? extends LootBagEntity> type, Level level) { super(type, level); }

    /** Gathers a dying player's drops, and the experience that survives, into bags where they fell. */
    static void collect(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var stacks = event.getDrops().stream().map(ItemEntity::getItem).filter(stack -> !stack.isEmpty()).toList();
        int experience = keepsExperience(player) ? 0 : LootBagRules.kept(LootBagRules.experience(player.experienceLevel, player.experienceProgress));
        if (stacks.isEmpty() && experience == 0) return;
        long now = System.currentTimeMillis();
        boolean open = SafeZone.frontier(player, now);
        var at = restingPlace(player);
        var bags = new ArrayList<LootBagEntity>();
        for (int from = 0; from == 0 || from < stacks.size(); from += SLOTS) {
            var bag = new LootBagEntity(LootBagContent.BAG.get(), player.level());
            bag.owner = player.getUUID(); bag.ownerName = player.getGameProfile().getName(); bag.open = open;
            bag.experience = from == 0 ? experience : 0;
            for (int i = from; i < Math.min(stacks.size(), from + SLOTS); i++) bag.contents.getItems().set(i - from, stacks.get(i).copy());
            bag.setPos(at); bag.setYRot(player.getYRot()); bag.settle(now); bags.add(bag);
        }
        // The drops stay ordinary drops unless every bag reached the world.
        for (var bag : bags) if (!player.level().addFreshEntity(bag)) { bags.forEach(Entity::discard); return; }
        event.setCanceled(true);
    }
    static void noOrbs(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !keepsExperience(player)) event.setCanceled(true);
    }
    static void ground(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.onGround())
            LAST_GROUND.put(player.getUUID(), new Ground(player.level().dimension(), player.position()));
    }
    static void left(PlayerEvent.PlayerLoggedOutEvent event) { LAST_GROUND.remove(event.getEntity().getUUID()); }

    private static boolean keepsExperience(ServerPlayer player) {
        return player.isSpectator() || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
    }
    /** Where the player died, or where they last stood if they fell out of the world. */
    private static Vec3 restingPlace(ServerPlayer player) {
        var ground = LAST_GROUND.get(player.getUUID());
        boolean inWorld = player.getY() >= player.level().getMinBuildHeight();
        return inWorld || ground == null || ground.level != player.level().dimension() ? player.position() : ground.at;
    }

    public int tier() { return entityData.get(TIER); }
    public Container contents() { return contents; }
    public int experience() { return experience; }
    public long deadline() { return deadline; }
    public boolean opens(Player player) { return !isRemoved() && (open || player.getUUID().equals(owner)); }

    private int contentTier() {
        int tier = LootBagRules.SACK;
        for (var stack : contents.getItems()) tier = Math.max(tier, LootBagContent.tier(stack));
        return tier;
    }
    /** The tier follows what is left and limits the time left; an emptied or expired bag is gone. */
    void settle(long now) {
        if (level().isClientSide) return;
        int tier = contentTier();
        deadline = LootBagRules.deadline(deadline, tier, now);
        entityData.set(TIER, tier);
        if (now >= deadline || contents.isEmpty() && experience == 0) discard();
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !Chunks.loaded(level(), blockPosition())) return;
        double floor = level().getMinBuildHeight();
        var fall = getDeltaMovement().add(0, -.04, 0);
        if (getY() < floor) { setPos(getX(), floor, getZ()); setDeltaMovement(Vec3.ZERO); }
        else if (Chunks.loaded(level(), BlockPos.containing(position().add(fall)))) {
            setDeltaMovement(fall); move(MoverType.SELF, fall); setDeltaMovement(getDeltaMovement().scale(.96));
        }
        if (tickCount % 20 == 0) settle(System.currentTimeMillis());
    }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        settle(System.currentTimeMillis());
        if (isRemoved()) return InteractionResult.FAIL;
        if (!opens(player)) {
            player.displayClientMessage(Component.literal("Only " + ownerName + " can open this."), true);
            return InteractionResult.FAIL;
        }
        if (experience > 0) { player.giveExperiencePoints(experience); experience = 0; }
        if (contents.isEmpty()) settle(System.currentTimeMillis()); else player.openMenu(this);
        return InteractionResult.CONSUME;
    }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return opens(player) ? new LootBagMenu(id, inventory, contents) : null;
    }
    @Override public Component getDisplayName() {
        return Component.literal(ownerName + "'s " + (tier() >= LootBagRules.STRONGBOX ? "strongbox" : tier() == LootBagRules.SATCHEL ? "satchel" : "sack"));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(TIER, LootBagRules.SACK); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putUUID("owner", owner); tag.putString("ownerName", ownerName); tag.putBoolean("open", open);
        tag.putLong("deadline", deadline); tag.putInt("experience", experience);
        ContainerHelper.saveAllItems(tag, contents.getItems(), registryAccess());
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("owner")) owner = tag.getUUID("owner");
        ownerName = tag.getString("ownerName"); open = tag.getBoolean("open");
        if (tag.contains("deadline")) deadline = tag.getLong("deadline");
        experience = tag.getInt("experience");
        ContainerHelper.loadAllItems(tag, contents.getItems(), registryAccess());
        entityData.set(TIER, contentTier());
    }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean isInvulnerableTo(DamageSource source) { return true; }
    @Override public boolean ignoreExplosion(Explosion explosion) { return true; }
    @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }
}
