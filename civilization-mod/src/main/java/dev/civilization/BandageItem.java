package dev.civilization;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A strip of Cloth bound over a wound. Each two seconds it is held in use mend one heart and spend one bandage, at the
 * calorie price of natural healing. Holding an item in use already slows its user to an eating pace.
 */
public final class BandageItem extends Item {
    public static final int TICKS = 40;
    public static final float HEALS = 2;

    public BandageItem(Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isHurt()) return InteractionResultHolder.fail(stack);
        if (!level.isClientSide && !CalorieFoodData.of(player).canHeal(player)) {
            player.displayClientMessage(Component.translatable("item.civilization.bandage.hungry"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }
    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return TICKS; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }
    @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) { if (user.isSprinting()) user.stopUsingItem(); }
    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide && user instanceof Player player && CalorieFoodData.of(player).heal(player, HEALS, "bandage")) {
            stack.shrink(1);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1, 1);
        }
        return stack;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.civilization.bandage.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
