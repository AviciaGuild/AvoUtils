package info.avicia.avoutils.features.chatbridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/**
 * Structured representation of a decoded Wynntils item serialized over the chat-bridge WebSocket
 * so AvoBot can validate and render a Minecraft-styled tooltip card in Discord.
 */
public record SharedItemData(
        String hash,
        String name,
        boolean shiny,
        String tier,
        Integer tierColor,
        String itemType,
        int level,
        String classReq,
        Float overallPercent,
        boolean perfect,
        boolean defective,
        int rerolls,
        int powderSlots,
        List<String> powders,
        CappedInt durability,
        CappedInt uses,
        int duration,
        int heal,
        int mana,
        BaseStats baseStats,
        ShinyStat shinyStat,
        List<Weighting> weightings,
        List<Identification> identifications,
        List<MajorId> majorIds,
        List<Section> sections,
        String lore
) {
    public SharedItemData {
        powders = powders == null ? List.of() : List.copyOf(powders);
        weightings = weightings == null ? List.of() : List.copyOf(weightings);
        identifications = identifications == null ? List.of() : List.copyOf(identifications);
        majorIds = majorIds == null ? List.of() : List.copyOf(majorIds);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }

    public record CappedInt(int current, int max) {}

    public record DamageRange(String element, int low, int high) {}

    public record ElementValue(String element, int value) {}

    public record BaseStats(
            int averageDps,
            int health,
            String attackSpeed,
            double hitsPerSecond,
            List<DamageRange> damages,
            List<ElementValue> defences,
            List<Integer> skills
    ) {
        public BaseStats {
            damages = damages == null ? List.of() : List.copyOf(damages);
            defences = defences == null ? List.of() : List.copyOf(defences);
            skills = skills == null ? List.of() : List.copyOf(skills);
        }
    }

    public record ShinyStat(String name, String value, int rerolls) {}

    public record Weighting(String source, String name, float percentage) {}

    public record Identification(String name, String value, Float roll, boolean positive) {}

    public record MajorId(String name, String description) {}

    public record Section(String title, List<String> lines) {
        public Section {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        if (hash != null && !hash.isBlank()) {
            obj.addProperty("hash", hash);
        }
        obj.addProperty("name", name);
        if (shiny) {
            obj.addProperty("shiny", true);
        }
        if (tier != null && !tier.isBlank()) {
            obj.addProperty("tier", tier);
        }
        if (tierColor != null) {
            obj.addProperty("tier_color", tierColor);
        }
        if (itemType != null && !itemType.isBlank()) {
            obj.addProperty("item_type", itemType);
        }
        if (level > 0) {
            obj.addProperty("level", level);
        }
        if (classReq != null && !classReq.isBlank()) {
            obj.addProperty("class_req", classReq);
        }
        if (overallPercent != null && Float.isFinite(overallPercent)) {
            obj.addProperty("overall_percent", roundTenth(overallPercent));
        }
        if (perfect) {
            obj.addProperty("perfect", true);
        }
        if (defective) {
            obj.addProperty("defective", true);
        }
        if (rerolls > 0) {
            obj.addProperty("rerolls", rerolls);
        }
        if (powderSlots > 0) {
            obj.addProperty("powder_slots", powderSlots);
        }
        if (!powders.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (String p : powders) {
                arr.add(p);
            }
            obj.add("powders", arr);
        }
        if (durability != null && durability.max() > 0) {
            obj.add("durability", serializeCapped(durability));
        }
        if (uses != null && uses.max() > 0) {
            obj.add("uses", serializeCapped(uses));
        }
        if (duration > 0) {
            obj.addProperty("duration", duration);
        }
        if (heal != 0) {
            obj.addProperty("heal", heal);
        }
        if (mana != 0) {
            obj.addProperty("mana", mana);
        }
        if (baseStats != null) {
            JsonObject bs = serializeBaseStats(baseStats);
            if (!bs.isEmpty()) {
                obj.add("base_stats", bs);
            }
        }
        if (shinyStat != null) {
            JsonObject ss = new JsonObject();
            ss.addProperty("name", shinyStat.name());
            ss.addProperty("value", shinyStat.value());
            if (shinyStat.rerolls() > 0) {
                ss.addProperty("rerolls", shinyStat.rerolls());
            }
            obj.add("shiny_stat", ss);
        }
        if (!weightings.isEmpty()) {
            JsonArray ws = new JsonArray();
            for (Weighting w : weightings) {
                JsonObject wo = new JsonObject();
                wo.addProperty("source", w.source());
                wo.addProperty("name", w.name());
                wo.addProperty("percentage", roundTenth(w.percentage()));
                ws.add(wo);
            }
            obj.add("weightings", ws);
        }
        if (!identifications.isEmpty()) {
            JsonArray ids = new JsonArray();
            for (Identification id : identifications) {
                JsonObject io = new JsonObject();
                io.addProperty("name", id.name());
                io.addProperty("value", id.value());
                if (id.roll() != null && Float.isFinite(id.roll())) {
                    io.addProperty("roll", roundTenth(id.roll()));
                }
                io.addProperty("positive", id.positive());
                ids.add(io);
            }
            obj.add("identifications", ids);
        }
        if (!majorIds.isEmpty()) {
            JsonArray mids = new JsonArray();
            for (MajorId mid : majorIds) {
                JsonObject mo = new JsonObject();
                mo.addProperty("name", mid.name());
                mo.addProperty("description", mid.description());
                mids.add(mo);
            }
            obj.add("major_ids", mids);
        }
        if (!sections.isEmpty()) {
            JsonArray secs = new JsonArray();
            for (Section sec : sections) {
                JsonObject so = new JsonObject();
                so.addProperty("title", sec.title());
                JsonArray lines = new JsonArray();
                for (String line : sec.lines()) {
                    lines.add(line);
                }
                so.add("lines", lines);
                secs.add(so);
            }
            obj.add("sections", secs);
        }
        if (lore != null && !lore.isBlank()) {
            obj.addProperty("lore", lore);
        }
        return obj;
    }

    private static JsonObject serializeCapped(CappedInt capped) {
        JsonObject obj = new JsonObject();
        obj.addProperty("current", capped.current());
        obj.addProperty("max", capped.max());
        return obj;
    }

    private static JsonObject serializeBaseStats(BaseStats stats) {
        JsonObject bs = new JsonObject();
        if (stats.averageDps() > 0) {
            bs.addProperty("average_dps", stats.averageDps());
        }
        if (stats.health() != 0) {
            bs.addProperty("health", stats.health());
        }
        if (stats.attackSpeed() != null && !stats.attackSpeed().isBlank()) {
            bs.addProperty("attack_speed", stats.attackSpeed());
        }
        if (stats.hitsPerSecond() > 0) {
            bs.addProperty("hits_per_second", Math.round(stats.hitsPerSecond() * 100.0) / 100.0);
        }
        if (!stats.damages().isEmpty()) {
            JsonArray dmgs = new JsonArray();
            for (DamageRange dr : stats.damages()) {
                JsonObject d = new JsonObject();
                d.addProperty("element", dr.element());
                d.addProperty("low", dr.low());
                d.addProperty("high", dr.high());
                dmgs.add(d);
            }
            bs.add("damages", dmgs);
        }
        if (!stats.defences().isEmpty()) {
            JsonArray defs = new JsonArray();
            for (ElementValue ev : stats.defences()) {
                JsonObject d = new JsonObject();
                d.addProperty("element", ev.element());
                d.addProperty("value", ev.value());
                defs.add(d);
            }
            bs.add("defences", defs);
        }
        if (stats.skills().stream().anyMatch(v -> v != null && v > 0)) {
            JsonArray sk = new JsonArray();
            for (Integer v : stats.skills()) {
                sk.add(v == null ? 0 : v);
            }
            bs.add("skills", sk);
        }
        return bs;
    }

    private static double roundTenth(float value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
