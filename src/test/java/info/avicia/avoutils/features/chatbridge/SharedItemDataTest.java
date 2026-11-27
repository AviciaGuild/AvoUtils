package info.avicia.avoutils.features.chatbridge;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedItemDataTest {

    @Test
    void toJsonSerializesFullGearItem() {
        SharedItemData item = new SharedItemData(
                "0123456789abcdef",
                "Warp",
                true,
                "Mythic",
                0xAA00AA,
                "Wand",
                99,
                "Mage/Dark Wizard",
                87.44f,
                false,
                false,
                3,
                3,
                List.of("Air", "Air", "Air"),
                null,
                null,
                0,
                0,
                0,
                new SharedItemData.BaseStats(
                        1825,
                        0,
                        "Normal",
                        2.05,
                        List.of(new SharedItemData.DamageRange("Air", 410, 650)),
                        List.of(),
                        List.of(0, 0, 0, 0, 130)
                ),
                new SharedItemData.ShinyStat("Wars Won", "42", 1),
                List.of(new SharedItemData.Weighting("Nori", "Main", 89.26f)),
                List.of(new SharedItemData.Identification("Walk Speed", "+189%", 94.23f, true)),
                List.of(new SharedItemData.MajorId("Transcendence", "25% chance for spells to cost no mana.")),
                List.of(),
                null
        );

        JsonObject json = item.toJson();
        assertEquals("0123456789abcdef", json.get("hash").getAsString());
        assertEquals("Warp", json.get("name").getAsString());
        assertTrue(json.get("shiny").getAsBoolean());
        assertEquals("Mythic", json.get("tier").getAsString());
        assertEquals(0xAA00AA, json.get("tier_color").getAsInt());
        assertEquals("Wand", json.get("item_type").getAsString());
        assertEquals(99, json.get("level").getAsInt());
        assertEquals(87.4, json.get("overall_percent").getAsDouble(), 0.001);
        assertEquals(3, json.get("rerolls").getAsInt());
        assertEquals(3, json.get("powder_slots").getAsInt());
        assertEquals(3, json.getAsJsonArray("powders").size());
        assertEquals(1825, json.getAsJsonObject("base_stats").get("average_dps").getAsInt());
        assertEquals("Wars Won", json.getAsJsonObject("shiny_stat").get("name").getAsString());
        assertEquals(89.3, json.getAsJsonArray("weightings").get(0).getAsJsonObject().get("percentage").getAsDouble(), 0.001);
        assertEquals(94.2, json.getAsJsonArray("identifications").get(0).getAsJsonObject().get("roll").getAsDouble(), 0.001);
        assertFalse(json.getAsJsonArray("identifications").get(0).getAsJsonObject().has("stars"));
        assertEquals("Transcendence", json.getAsJsonArray("major_ids").get(0).getAsJsonObject().get("name").getAsString());
        assertFalse(json.has("lore"));
        assertFalse(json.has("durability"));
        assertFalse(json.has("uses"));
        assertFalse(json.has("duration"));
        assertFalse(json.has("heal"));
        assertFalse(json.has("mana"));
        assertFalse(json.has("sections"));
    }

    @Test
    void toJsonSerializesConsumableMetaFields() {
        SharedItemData potion = new SharedItemData(
                "fedcba9876543210",
                "War Brew",
                false,
                "Crafted",
                null,
                "Potion",
                103,
                null,
                null,
                false,
                false,
                0,
                0,
                List.of(),
                null,
                new SharedItemData.CappedInt(3, 3),
                180,
                1800,
                60,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                "Crafted by Avicia"
        );

        JsonObject json = potion.toJson();
        assertEquals(3, json.getAsJsonObject("uses").get("current").getAsInt());
        assertEquals(180, json.get("duration").getAsInt());
        assertEquals(1800, json.get("heal").getAsInt());
        assertEquals(60, json.get("mana").getAsInt());
        assertEquals("Crafted by Avicia", json.get("lore").getAsString());
    }

    @Test
    void toJsonOmitsEmptyOptionalFields() {
        SharedItemData minimal = new SharedItemData(
                "abcdef0123456789",
                "Mystery Item",
                false,
                null,
                null,
                null,
                0,
                null,
                null,
                false,
                false,
                0,
                0,
                null,
                null,
                null,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        JsonObject json = minimal.toJson();
        assertEquals("Mystery Item", json.get("name").getAsString());
        assertFalse(json.has("shiny"));
        assertFalse(json.has("tier"));
        assertFalse(json.has("level"));
        assertFalse(json.has("overall_percent"));
        assertFalse(json.has("base_stats"));
        assertFalse(json.has("identifications"));
    }
}
