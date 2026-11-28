package dev.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Swept segment collision prevents fast projectiles tunnelling through targets. */
@EventBusSubscriber(modid = "civilization")
public final class PatersonBullet extends Projectile {
    /** A bullet's own kind of harm; its tags carry it past shields and armour enchantments. */
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("civilization", "bullet"));
    public static final float HEADSHOT = 1.5f;
    private double damage=8,gravity=.025,drag=.995;
    private int lifetime=60;
    public PatersonBullet(EntityType<? extends PatersonBullet> type,Level level){super(type,level);if(!level.isClientSide){damage=FirearmConfig.DAMAGE.get();gravity=FirearmConfig.GRAVITY.get();drag=FirearmConfig.DRAG.get();lifetime=FirearmConfig.LIFETIME.get();}}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){}
    @Override public void tick(){
        super.tick();if(tickCount>lifetime||!Chunks.loaded(level(),blockPosition())){discard();return;}
        var hit=ProjectileUtil.getHitResultOnMoveVector(this,this::canHitEntity);
        if(!level().isClientSide&&hit.getType()!=HitResult.Type.MISS){
            // Whether the shot may hurt its target is the target's own damage rule, as for any weapon.
            if(hit instanceof EntityHitResult e&&getOwner() instanceof Player p)e.getEntity().hurt(source(p),(float)damage*(headshot(e.getEntity())?HEADSHOT:1));
            discard();return;
        }
        var v=getDeltaMovement();setPos(position().add(v));updateRotation();setDeltaMovement(v.scale(drag).add(0,-gravity,0));
    }
    public DamageSource source(Player shooter) { return damageSources().source(DAMAGE, this, shooter); }
    /** A hit on the head, taken as the part of the body centred on the eyes, of someone wearing no helmet. */
    private boolean headshot(Entity target) {
        if (!(target instanceof LivingEntity living) || living.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof ArmorItem) return false;
        double chin = living.getEyeY() - 1.5 * (living.getBbHeight() - living.getEyeHeight());
        // The same generous outline the flight check hit, so every hit has a point of entry.
        return living.getBoundingBox().inflate(.3).clip(position(), position().add(getDeltaMovement())).filter(entry -> entry.y >= chin).isPresent();
    }
    /** Armour gives a bullet half its usual protection. That protection tops out at 80%, so the half is never more than the agreed 40%. */
    @SubscribeEvent public static void armour(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DAMAGE)) event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, taken) -> taken / 2);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t){super.addAdditionalSaveData(t);t.putDouble("damage",damage);t.putDouble("gravity",gravity);t.putDouble("drag",drag);t.putInt("lifetime",lifetime);t.putInt("age",tickCount);}
    @Override protected void readAdditionalSaveData(CompoundTag t){super.readAdditionalSaveData(t);damage=Math.clamp(t.getDouble("damage"),.1,100);gravity=Math.clamp(t.getDouble("gravity"),0,1);drag=Math.clamp(t.getDouble("drag"),.5,1);lifetime=Math.clamp(t.getInt("lifetime"),1,200);tickCount=Math.max(0,t.getInt("age"));}
}
