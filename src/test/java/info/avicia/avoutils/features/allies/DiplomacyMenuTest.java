package info.avicia.avoutils.features.allies;

import info.avicia.avoutils.features.allies.DiplomacyMenu.Ally;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiplomacyMenuTest {

    /** The names of a menu's items by slot: the given ones from the first ally slot on, the other slots empty. */
    static List<String> menu(String... allySlots) {
        List<String> names = new ArrayList<>(Collections.nCopies(9, null));
        for (int i = 0; i < allySlots.length; i++) {
            names.set(DiplomacyMenu.FIRST_ALLY_SLOT + i, allySlots[i]);
        }
        return names;
    }

    @Test
    void recognizesTheGuildsDiplomacyMenuByTitle() {
        assertTrue(DiplomacyMenu.isDiplomacyMenu("Avicia: Diplomacy"));
        assertTrue(DiplomacyMenu.isDiplomacyMenu("§f\uE000 Avicia: Diplomacy"));
        assertTrue(DiplomacyMenu.isDiplomacyMenu("avicia: diplomacy"));
        assertFalse(DiplomacyMenu.isDiplomacyMenu("Avicia: Manage"));
        assertFalse(DiplomacyMenu.isDiplomacyMenu("Avicia: Diplomacy Settings"));
        assertFalse(DiplomacyMenu.isDiplomacyMenu("Otherguild: Diplomacy"));
        assertFalse(DiplomacyMenu.isDiplomacyMenu(""));
        assertFalse(DiplomacyMenu.isDiplomacyMenu(null));
    }

    @Test
    void readsTheAlliedGuildsWithTheirTags() {
        assertEquals(List.of(new Ally("Titans Valor", "ANO"), new Ally("The Aquarium", "TAq")),
                DiplomacyMenu.parseAllies(menu("§a§lTitans Valor [ANO]", "§a§lThe Aquarium§3 [§bTAq§3]")));
    }

    @Test
    void readsAllSevenAllySlots() {
        List<Ally> allies = DiplomacyMenu.parseAllies(
                menu("A Guild [AAA]", "B Guild [BBB]", "C Guild [CCC]", "D Guild [DDD]", "E Guild [EEE]",
                        "F Guild [FFF]", "G Guild [GGGG]"));

        assertEquals(7, allies.size());
        assertEquals(new Ally("G Guild", "GGGG"), allies.getLast());
    }

    @Test
    void skipsTheEmptySlots() {
        assertEquals(List.of(new Ally("Titans Valor", "ANO"), new Ally("Eden", "EDN")),
                DiplomacyMenu.parseAllies(menu(null, "Titans Valor [ANO]", "", "  ", "Eden [EDN]")));
    }

    @Test
    void noAlliedGuildsIsAnEmptyList() {
        assertEquals(List.of(), DiplomacyMenu.parseAllies(menu()));
    }

    @Test
    void onlyReadsTheAllySlots() {
        List<String> names = new ArrayList<>(Collections.nCopies(54, "§7Some other item"));
        names.set(0, "§bAvicia §3[AVO]");
        names.set(1, null);
        for (int slot = DiplomacyMenu.FIRST_ALLY_SLOT; slot <= DiplomacyMenu.LAST_ALLY_SLOT; slot++) {
            names.set(slot, null);
        }
        names.set(4, "Titans Valor [ANO]");

        assertEquals(List.of(new Ally("Titans Valor", "ANO")), DiplomacyMenu.parseAllies(names));
    }

    @Test
    void aMenuWithoutAllItsItemsCantBeRead() {
        assertNull(DiplomacyMenu.parseAllies(null));
        assertNull(DiplomacyMenu.parseAllies(List.of()));
        assertNull(DiplomacyMenu.parseAllies(new ArrayList<>(Collections.nCopies(8, null))));
    }

    @Test
    void oneItemThatIsNotAnAlliedGuildRefusesTheWholeMenu() {
        for (String item : List.of("Loading...", "§7Empty Slot", "Titans Valor", "Titans Valor [TOOLONG]",
                "Titans Valor [A1]", "[ANO]", "Titans_Valor [ANO]", "<@123> [ANO]", "Avicia [AVO]",
                "x".repeat(65) + " [ANO]")) {
            assertNull(DiplomacyMenu.parseAllies(menu("Eden [EDN]", item)), item);
        }
    }

    @Test
    void listsAGuildOnce() {
        assertEquals(List.of(new Ally("Titans Valor", "ANO")),
                DiplomacyMenu.parseAllies(menu("Titans Valor [ANO]", "titans valor [ANO]")));
    }
}
