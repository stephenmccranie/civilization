package dev.civilization;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A six-row chest view that only gives: no bag slot accepts a stack. */
public final class LootBagMenu extends ChestMenu {
    public LootBagMenu(int id, Inventory inventory) { this(id, inventory, new SimpleContainer(LootBagEntity.SLOTS)); }
    public LootBagMenu(int id, Inventory inventory, Container contents) {
        super(LootBagContent.MENU.get(), id, inventory, contents, 6);
        for (int i = 0; i < LootBagEntity.SLOTS; i++) {
            var chest = slots.get(i);
            var slot = new Slot(contents, i, chest.x, chest.y) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            };
            slot.index = i; slots.set(i, slot);
        }
    }
}
