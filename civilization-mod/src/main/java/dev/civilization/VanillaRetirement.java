package dev.civilization;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What Survival play can no longer come by. Retired IDs remain registered so existing inventories and worlds still
 * load, but nothing drops, trades, brews or lists them. The ender pearl is not retired, since the Eye of Ender is made
 * of it, but nobody throws one.
 */
public final class VanillaRetirement {
    private VanillaRetirement() {}
    public static final Set<Item> ITEMS = Set.of(Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK,
            Items.FURNACE, Items.BLAST_FURNACE, Items.SMOKER, Items.FURNACE_MINECART,
            Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE, Items.ELYTRA, Items.MACE);
    /** Healing and regeneration in every strength; a bottle, splash, cloud or arrow of one is retired with it. */
    public static final Set<Holder<Potion>> POTIONS = Set.of(Potions.HEALING, Potions.STRONG_HEALING,
            Potions.REGENERATION, Potions.LONG_REGENERATION, Potions.STRONG_REGENERATION);
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Civilization.MOD_ID);
    static { LOOT.register("retired", () -> Loot.CODEC); }

    public static boolean retired(ItemStack stack) {
        return ITEMS.contains(stack.getItem())
                || stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion().filter(POTIONS::contains).isPresent();
    }
    /** Every retired stack a listing could show. */
    public static List<ItemStack> stacks() {
        var stacks = new ArrayList<ItemStack>();
        for (var item : ITEMS) stacks.add(new ItemStack(item));
        for (var potion : POTIONS) for (var form : List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW))
            stacks.add(PotionContents.createItemStack(form, potion));
        return stacks;
    }
    public static void register(IEventBus bus) {
        LOOT.register(bus);
        bus.addListener(VanillaRetirement::creative);
        bus.addListener(VanillaRetirement::goldenApple);
        NeoForge.EVENT_BUS.addListener(VanillaRetirement::pearl);
    }
    /** Using an ender pearl throws nothing and says so, in any game mode. */
    private static void pearl(PlayerInteractEvent.RightClickItem event) {
        if (!event.getItemStack().is(Items.ENDER_PEARL)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        event.getEntity().displayClientMessage(Component.translatable("message.civilization.pearl_not_thrown"), true);
        // A client without this rule has already taken the pearl from its own hand, so it is shown the hand again
        if (event.getEntity() instanceof ServerPlayer player) player.inventoryMenu.sendAllDataToRemote();
    }
    private static void creative(BuildCreativeModeTabContentsEvent event) {
        for (var stack : stacks()) event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }
    /** A golden apple keeps its absorption and loses its regeneration. */
    private static void goldenApple(ModifyDefaultComponentsEvent event) {
        var food = Foods.GOLDEN_APPLE;
        event.modify(Items.GOLDEN_APPLE, patch -> patch.set(DataComponents.FOOD, new FoodProperties(food.nutrition(), food.saturation(), food.canAlwaysEat(),
                food.eatSeconds(), food.usingConvertsTo(), food.effects().stream().filter(given -> !given.effect().is(MobEffects.REGENERATION)).toList())));
    }

    /** Takes retired stacks out of whatever any loot table yields: chests, creatures, bartering, fishing and gifts alike. */
    private static final class Loot extends LootModifier {
        static final MapCodec<Loot> CODEC = RecordCodecBuilder.mapCodec(instance -> codecStart(instance).apply(instance, Loot::new));
        private Loot(LootItemCondition[] conditions) { super(conditions); }
        @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) { loot.removeIf(VanillaRetirement::retired); return loot; }
        @Override public MapCodec<? extends IGlobalLootModifier> codec() { return CODEC; }
    }
}
