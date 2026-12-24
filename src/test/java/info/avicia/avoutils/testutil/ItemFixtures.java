package info.avicia.avoutils.testutil;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.stream.IntStream;

/** Menu items for unit tests without a running client. */
public final class ItemFixtures {

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Items.EMERALD.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
    }

    private ItemFixtures() {
    }

    /** An item with these lines of lore: a new stack each time, like the ones the server sends. */
    public static ItemStack itemWithLore(List<String> lines) {
        ItemStack item = new ItemStack(Items.EMERALD);
        item.set(DataComponents.LORE, new ItemLore(lines.stream().<Component>map(Component::literal).toList()));
        return item;
    }

    /** The slots of a menu that shows this container. */
    public static List<Slot> slots(Container container) {
        return IntStream.range(0, container.getContainerSize())
                .mapToObj(i -> new Slot(container, i, 0, 0, Slot.Section.CONTAINER)).toList();
    }
}
