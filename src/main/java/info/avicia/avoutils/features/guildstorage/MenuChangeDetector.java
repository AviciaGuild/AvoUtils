package info.avicia.avoutils.features.guildstorage;

import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Notices when an open menu shows other items, cheaply enough to ask every frame. For each item the server sends, the
 * game puts a new stack in the slot, so it only compares which stacks are there and reads nothing from them.
 */
final class MenuChangeDetector {
    private ItemStack[] seen = new ItemStack[0];

    /** Whether the menu's items changed since the last call. The player's own inventory below them doesn't count. */
    boolean hasNewItems(List<Slot> slots) {
        boolean changed = false;
        if (seen.length != slots.size()) {
            seen = new ItemStack[slots.size()];
            changed = true;
        }
        for (int i = 0; i < seen.length; i++) {
            Slot slot = slots.get(i);
            if (slot.container instanceof Inventory) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (stack != seen[i]) {
                seen[i] = stack;
                changed = true;
            }
        }
        return changed;
    }

    void reset() {
        seen = new ItemStack[0];
    }
}
