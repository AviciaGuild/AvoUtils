package info.avicia.avoutils.features.guildstorage;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static info.avicia.avoutils.testutil.ItemFixtures.itemWithLore;
import static info.avicia.avoutils.testutil.ItemFixtures.slots;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MenuChangeDetectorTest {

    private final MenuChangeDetector detector = new MenuChangeDetector();

    @Test
    void noticesEveryItemTheServerSends() {
        List<String> lore = List.of("Emeralds: 1,000 / 5,000");
        SimpleContainer menu = menuOf(2);
        List<Slot> slots = slots(menu);
        assertTrue(detector.hasNewItems(slots));
        assertFalse(detector.hasNewItems(slots));

        menu.setItem(1, itemWithLore(lore));
        assertTrue(detector.hasNewItems(slots));
        assertFalse(detector.hasNewItems(slots));

        menu.setItem(1, itemWithLore(lore));
        assertTrue(detector.hasNewItems(slots));
    }

    @Test
    void noticesAnotherMenu() {
        detector.hasNewItems(slots(menuOf(2)));

        assertTrue(detector.hasNewItems(slots(menuOf(1))));
    }

    @Test
    void looksAtTheMenuAgainAfterAReset() {
        List<Slot> slots = slots(menuOf(2));
        detector.hasNewItems(slots);
        detector.reset();

        assertTrue(detector.hasNewItems(slots));
    }

    @Test
    void ignoresThePlayersOwnInventory() {
        Inventory inventory = mock(Inventory.class);
        when(inventory.getContainerSize()).thenReturn(1);

        detector.hasNewItems(slots(inventory));

        verify(inventory, never()).getItem(anyInt());
    }

    private static SimpleContainer menuOf(int size) {
        return new SimpleContainer(size);
    }
}
