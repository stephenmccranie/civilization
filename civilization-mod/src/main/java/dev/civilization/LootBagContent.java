package dev.civilization;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The bag a death leaves behind, and the two item tags that raise its tier above a sack. */
public final class LootBagContent {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "civilization");
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, "civilization");
    public static final DeferredHolder<EntityType<?>, EntityType<LootBagEntity>> BAG = ENTITIES.register("loot_bag",
            () -> EntityType.Builder.<LootBagEntity>of(LootBagEntity::new, MobCategory.MISC).sized(.75f, .6f).fireImmune()
                    .clientTrackingRange(8).updateInterval(3).build("civilization:loot_bag"));
    public static final DeferredHolder<MenuType<?>, MenuType<LootBagMenu>> MENU = MENUS.register("loot_bag",
            () -> new MenuType<>(LootBagMenu::new, FeatureFlags.DEFAULT_FLAGS));
    private static final TagKey<Item> SATCHEL_GOODS = tag("satchel_goods"), STRONGBOX_GOODS = tag("strongbox_goods");

    private LootBagContent() {}

    private static TagKey<Item> tag(String name) { return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("civilization", name)); }
    /** The single most valuable stack sets a bag's tier; quantity never does. */
    public static int tier(ItemStack stack) {
        return stack.is(STRONGBOX_GOODS) ? LootBagRules.STRONGBOX : stack.is(SATCHEL_GOODS) ? LootBagRules.SATCHEL : LootBagRules.SACK;
    }
    public static void register(IEventBus bus) {
        ENTITIES.register(bus); MENUS.register(bus);
        // Lowest priority: the bag takes whatever every other system decided the death drops.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LootBagEntity::collect);
        NeoForge.EVENT_BUS.addListener(LootBagEntity::noOrbs);
        NeoForge.EVENT_BUS.addListener(LootBagEntity::ground);
        NeoForge.EVENT_BUS.addListener(LootBagEntity::left);
    }
}
