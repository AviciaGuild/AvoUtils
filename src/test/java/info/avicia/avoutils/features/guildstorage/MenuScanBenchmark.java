package info.avicia.avoutils.features.guildstorage;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.BooleanSupplier;

import static info.avicia.avoutils.testutil.ItemFixtures.itemWithLore;
import static info.avicia.avoutils.testutil.ItemFixtures.slots;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the storage tracker costs per frame while a menu is open, against reading every item each frame like it used to.
 * Run it with {@code gradlew benchmark}.
 */
@Tag("benchmark")
class MenuScanBenchmark {

    private static final int ITEMS = 54;
    private static final List<String> LORE = List.of(
            "§5Mythic Item §7[1/3]", "§a✔ §7Combat Lv. Min: §f105", "§c✖ §7Strength Min: §f65", "",
            "§6✣ Neutral Damage: 210-315", "§e✦ Thunder Damage: 0-540", "", "§a+31% §7Main Attack Damage",
            "§a+1250 §7Health", "§c-12% §7Walk Speed", "§a+18/3s §7Mana Regen", "§a+22% §7Loot Bonus",
            "§a+9 §7Dexterity", "§7[1/3] Powder Slots §8[§e✦§8]", "§8Mythic Item",
            "§7Right-Click to §fopen§7, then (§fshift§7) to view more");

    @Test
    void aFullBankPage() {
        SimpleContainer bank = new SimpleContainer(ITEMS);
        for (int i = 0; i < ITEMS; i++) {
            bank.setItem(i, itemWithLore(LORE));
        }
        List<Slot> slots = slots(bank);
        MenuChangeDetector detector = new MenuChangeDetector();
        detector.hasNewItems(slots);

        double before = millisPerFrame(() -> GuildStorageFeature.extractSnapshot(slots) == null);
        double now = millisPerFrame(() -> !detector.hasNewItems(slots));

        System.out.printf("A menu with %d items of %d lines, per frame:%n", ITEMS, LORE.size());
        System.out.printf("  before, reading every item:   %.4f ms%n", before);
        System.out.printf("  now, checking for new items:  %.4f ms%n", now);
        System.out.printf("  A whole frame takes 16.7 ms at 60 FPS and 6.9 ms at 144 FPS.%n");
        assertTrue(now < before / 100, "Checking for new items should cost next to nothing");
    }

    /** The first run only gives Java the time to optimize the code. */
    private static double millisPerFrame(BooleanSupplier frame) {
        run(frame);
        return run(frame);
    }

    private static double run(BooleanSupplier frame) {
        long start = System.nanoTime();
        long frames = 0;
        while (System.nanoTime() - start < 1_500_000_000L) {
            assertTrue(frame.getAsBoolean());
            frames++;
        }
        return (System.nanoTime() - start) / 1e6 / frames;
    }
}
