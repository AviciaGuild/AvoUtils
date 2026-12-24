package info.avicia.avoutils.features.chatbridge;

import com.wynntils.core.components.Models;
import com.wynntils.core.components.Services;
import com.wynntils.models.character.type.ClassType;
import com.wynntils.models.elements.type.Element;
import com.wynntils.models.elements.type.Powder;
import com.wynntils.models.elements.type.Skill;
import com.wynntils.models.gear.type.GearAttackSpeed;
import com.wynntils.models.gear.type.GearInfo;
import com.wynntils.models.gear.type.GearMajorId;
import com.wynntils.models.gear.type.GearRequirements;
import com.wynntils.models.gear.type.GearTier;
import com.wynntils.models.gear.type.ItemWeightSource;
import com.wynntils.models.items.WynnItem;
import com.wynntils.models.items.items.game.CraftedConsumableItem;
import com.wynntils.models.items.items.game.CraftedGearItem;
import com.wynntils.models.items.items.game.GearItem;
import com.wynntils.models.items.items.game.MountItem;
import com.wynntils.models.items.properties.CraftedItemProperty;
import com.wynntils.models.items.properties.DurableItemProperty;
import com.wynntils.models.items.properties.GearTierItemProperty;
import com.wynntils.models.items.properties.GearTypeItemProperty;
import com.wynntils.models.items.properties.IdentifiableItemProperty;
import com.wynntils.models.items.properties.LeveledItemProperty;
import com.wynntils.models.items.properties.NamedItemProperty;
import com.wynntils.models.items.properties.PowderedItemProperty;
import com.wynntils.models.items.properties.RerollableItemProperty;
import com.wynntils.models.items.properties.ShinyItemProperty;
import com.wynntils.models.mount.type.MountInfo;
import com.wynntils.models.mount.type.MountStat;
import com.wynntils.models.mount.type.MountType;
import com.wynntils.models.stats.StatCalculator;
import com.wynntils.models.stats.type.DamageType;
import com.wynntils.models.stats.type.FixedStats;
import com.wynntils.models.stats.type.ShinyStat;
import com.wynntils.models.stats.type.StatActualValue;
import com.wynntils.models.stats.type.StatPossibleValues;
import com.wynntils.models.stats.type.StatType;
import com.wynntils.models.wynnitem.type.NamedItemEffect;
import com.wynntils.services.itemweight.type.ItemWeighting;
import com.wynntils.utils.EncodedByteBuffer;
import com.wynntils.utils.type.CappedValue;
import com.wynntils.utils.type.ErrorOr;
import com.wynntils.utils.type.Pair;
import com.wynntils.utils.type.RangedValue;
import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.WynntilsMod;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.TextColor;

/**
 * Optional integration with Wynntils (&gt;= 5.0.0-beta.3).
 *
 * All Wynntils class references are confined to {@link Impl} so {@link ChatBridgeFeature}
 * loads and runs cleanly when Wynntils is absent.
 */
final class WynntilsItemBridge {

    private static boolean worldCheckFailureLogged;

    private WynntilsItemBridge() {
    }

    /**
     * Whether Wynntils is installed and currently on a Wynncraft game world (the condition
     * required for Wynntils's {@code ChatItemFeature} to decode bridged Discord chat items).
     */
    static boolean isOnWynncraftWorld() {
        if (!WynntilsMod.isLoaded()) {
            return false;
        }
        try {
            return Impl.isOnWorld();
        } catch (LinkageError | RuntimeException e) {
            if (!worldCheckFailureLogged) {
                worldCheckFailureLogged = true;
                AvoUtilsMod.LOGGER.warn("[AvoUtils] [ChatBridge] Couldn't ask Wynntils if this is a Wynncraft world,"
                        + " so items shared from Discord show without their stats. This is only logged once.", e);
            }
            return false;
        }
    }

    /**
     * Decodes a raw Wynntils encoded item string into a {@link SharedItemData} payload.
     * Returns empty if Wynntils is absent, unsupported, or reports a decoding error.
     */
    static Optional<SharedItemData> decode(String encodedData, String craftedName, String hash) {
        if (encodedData == null || encodedData.isEmpty() || !WynntilsMod.isLoaded()) {
            return Optional.empty();
        }
        try {
            return Impl.decode(encodedData, craftedName, hash);
        } catch (LinkageError | RuntimeException e) {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [ChatBridge] Wynntils item decode failed", e);
            return Optional.empty();
        }
    }

    /** Isolated inner class holding all compile-only Wynntils references. */
    private static final class Impl {
        private static final List<Skill> SKILL_ORDER = List.of(
                Skill.STRENGTH, Skill.DEXTERITY, Skill.INTELLIGENCE, Skill.DEFENCE, Skill.AGILITY);

        private static boolean isOnWorld() {
            return Models.WorldState != null && Models.WorldState.onWorld();
        }

        private static Optional<SharedItemData> decode(String encodedData, String craftedName, String hash) {
            EncodedByteBuffer buffer = EncodedByteBuffer.fromUtf16String(encodedData);
            ErrorOr<WynnItem> decoded = Models.ItemEncoding.decodeItemWithTrustedName(buffer, craftedName);
            if (decoded == null || decoded.hasError()) {
                if (decoded != null) {
                    AvoUtilsMod.LOGGER.debug("[AvoUtils] [ChatBridge] Wynntils rejected encoded item: {}", decoded.getError());
                }
                return Optional.empty();
            }
            WynnItem item = decoded.getValue();
            if (item == null) {
                return Optional.empty();
            }
            return Optional.of(extractItemData(item, hash));
        }

        private static SharedItemData extractItemData(WynnItem item, String hash) {
            String name = cleanText(item instanceof NamedItemProperty named
                    ? named.getName()
                    : item.getClass().getSimpleName());

            Optional<ShinyStat> shinyOpt = item instanceof ShinyItemProperty shinyProp
                    ? shinyProp.getShinyStat()
                    : Optional.empty();
            boolean shiny = shinyOpt.isPresent();
            SharedItemData.ShinyStat shinyStat = shinyOpt.map(Impl::extractShinyStat).orElse(null);

            String tier = null;
            Integer tierColor = null;
            if (item instanceof GearTierItemProperty tierProp && tierProp.getGearTier() != null) {
                GearTier gt = tierProp.getGearTier();
                tier = prettyEnum(gt.getName());
                TextColor color = gt.getTextColor();
                if (color != null) {
                    tierColor = color.getValue();
                }
            }

            String itemType = extractItemType(item);
            int level = item instanceof LeveledItemProperty leveled ? Math.max(0, leveled.getLevel()) : 0;

            String classReq = extractClassReq(item);

            Float overallPercent = extractOverallPercent(item);
            boolean perfect = false;
            boolean defective = false;
            if (item instanceof IdentifiableItemProperty<?, ?> identProp) {
                perfect = identProp.isPerfect();
                defective = identProp.isDefective();
            }

            int rerolls = item instanceof RerollableItemProperty rerollProp ? Math.max(0, rerollProp.getRerollCount()) : 0;

            int powderSlots = 0;
            List<String> powders = List.of();
            if (item instanceof PowderedItemProperty powderProp) {
                powderSlots = Math.max(0, powderProp.getPowderSlots());
                List<Pair<Powder, Integer>> rawPowders = powderProp.getPowders();
                if (rawPowders != null && !rawPowders.isEmpty()) {
                    List<String> extracted = new ArrayList<>(rawPowders.size());
                    for (Pair<Powder, Integer> entry : rawPowders) {
                        if (entry != null && entry.key() != null) {
                            extracted.add(prettyEnum(entry.key().name()));
                        }
                    }
                    powders = extracted;
                }
            }

            SharedItemData.CappedInt durability = null;
            if (item instanceof DurableItemProperty durProp && durProp.getDurability() != null) {
                CappedValue dur = durProp.getDurability();
                if (dur.max() > 0) {
                    durability = new SharedItemData.CappedInt(dur.current(), dur.max());
                }
            }

            SharedItemData.CappedInt uses = null;
            int duration = 0;
            int heal = 0;
            int mana = 0;
            if (item instanceof CraftedConsumableItem consumable) {
                if (consumable.getUses() != null && consumable.getUses().max() > 0) {
                    CappedValue u = consumable.getUses();
                    uses = new SharedItemData.CappedInt(u.current(), u.max());
                }
                duration = Math.max(0, consumable.getDuration());
                if (consumable.getNamedEffects() != null) {
                    for (NamedItemEffect eff : consumable.getNamedEffects()) {
                        if (eff == null || eff.type() == null) continue;
                        switch (eff.type()) {
                            case DURATION -> {
                                if (duration == 0) {
                                    duration = Math.max(0, eff.value());
                                }
                            }
                            case HEAL -> heal = eff.value();
                            case MANA -> mana = eff.value();
                        }
                    }
                }
            }

            SharedItemData.BaseStats baseStats = extractBaseStats(item);
            List<SharedItemData.Weighting> weightings = extractWeightings(item);
            List<SharedItemData.Identification> identifications = extractIdentifications(item);
            List<SharedItemData.MajorId> majorIds = extractMajorIds(item);
            List<SharedItemData.Section> sections = extractSections(item);
            String lore = extractLore(item);

            return new SharedItemData(
                    hash,
                    name,
                    shiny,
                    tier,
                    tierColor,
                    itemType,
                    level,
                    classReq,
                    overallPercent,
                    perfect,
                    defective,
                    rerolls,
                    powderSlots,
                    powders,
                    durability,
                    uses,
                    duration,
                    heal,
                    mana,
                    baseStats,
                    shinyStat,
                    weightings,
                    identifications,
                    majorIds,
                    sections,
                    lore
            );
        }

        private static String extractItemType(WynnItem item) {
            if (item instanceof GearTypeItemProperty typeProp && typeProp.getGearType() != null) {
                return prettyEnum(typeProp.getGearType().name());
            }
            if (item instanceof CraftedConsumableItem consumable && consumable.getConsumableType() != null) {
                return prettyEnum(consumable.getConsumableType().name());
            }
            if (item instanceof MountItem mount) {
                MountType mountType = mount.getMountType();
                String prefix = mountType != null ? prettyEnum(mountType.name()) + " " : "";
                return prefix + (mount.isSummonItem() ? "Summon" : "Mount");
            }
            return prettyEnum(item.getClass().getSimpleName().replaceAll("Item$", ""));
        }

        private static String extractClassReq(WynnItem item) {
            ClassType ct = null;
            if (item instanceof IdentifiableItemProperty<?, ?> identProp) {
                ct = identProp.getRequiredClass();
            } else if (item instanceof CraftedItemProperty craftedProp) {
                ct = craftedProp.getRequiredClass();
            }
            if (ct == null || ct == ClassType.NONE) {
                return null;
            }
            return cleanText(ct.getFullName());
        }

        private static Float extractOverallPercent(WynnItem item) {
            if (item instanceof IdentifiableItemProperty<?, ?> identProp && identProp.hasOverallValue()) {
                float pct = identProp.getOverallPercentage();
                return Float.isFinite(pct) ? pct : null;
            }
            if (item instanceof CraftedItemProperty craftedProp && craftedProp.hasOverallValue()) {
                float pct = craftedProp.getOverallPercentage();
                return Float.isFinite(pct) ? pct : null;
            }
            return null;
        }

        private static SharedItemData.BaseStats extractBaseStats(WynnItem item) {
            if (item instanceof GearItem gearItem && gearItem.getItemInfo() != null) {
                GearInfo info = gearItem.getItemInfo();
                FixedStats fixed = info.fixedStats();
                GearRequirements reqs = info.requirements();
                return buildBaseStats(
                        fixed.averageDps(),
                        fixed.healthBuff(),
                        fixed.attackSpeed().orElse(null),
                        fixed.damages(),
                        fixed.defences(),
                        reqs);
            }
            if (item instanceof CraftedGearItem crafted) {
                return buildBaseStats(
                        Math.max(0, crafted.getDps()),
                        crafted.getHealth(),
                        crafted.getAttackSpeed().orElse(null),
                        crafted.getDamages(),
                        crafted.getDefences(),
                        crafted.getRequirements());
            }
            return null;
        }

        private static SharedItemData.BaseStats buildBaseStats(
                int averageDps,
                int health,
                GearAttackSpeed attackSpeed,
                List<Pair<DamageType, RangedValue>> rawDamages,
                List<Pair<Element, Integer>> rawDefences,
                GearRequirements reqs
        ) {
            String speedName = attackSpeed != null ? cleanText(attackSpeed.getName()) : null;
            double hits = attackSpeed != null ? attackSpeed.getHitsPerSecond() : 0.0;

            List<SharedItemData.DamageRange> damages = new ArrayList<>();
            if (rawDamages != null) {
                for (Pair<DamageType, RangedValue> pair : rawDamages) {
                    if (pair != null && pair.key() != null && pair.value() != null) {
                        damages.add(new SharedItemData.DamageRange(
                                prettyEnum(pair.key().name()), pair.value().low(), pair.value().high()));
                    }
                }
            }

            List<SharedItemData.ElementValue> defences = new ArrayList<>();
            if (rawDefences != null) {
                for (Pair<Element, Integer> pair : rawDefences) {
                    if (pair != null && pair.key() != null && pair.value() != null) {
                        defences.add(new SharedItemData.ElementValue(
                                prettyEnum(pair.key().name()), pair.value()));
                    }
                }
            }

            Integer[] skills = {0, 0, 0, 0, 0};
            if (reqs != null && reqs.skills() != null) {
                for (Pair<Skill, Integer> pair : reqs.skills()) {
                    if (pair != null && pair.key() != null && pair.value() != null) {
                        int idx = SKILL_ORDER.indexOf(pair.key());
                        if (idx >= 0) {
                            skills[idx] = pair.value();
                        }
                    }
                }
            }

            List<Integer> skillList = List.of(skills);
            boolean hasAnySkill = skillList.stream().anyMatch(v -> v > 0);
            if (averageDps <= 0 && health == 0 && speedName == null && damages.isEmpty() && defences.isEmpty() && !hasAnySkill) {
                return null;
            }
            return new SharedItemData.BaseStats(averageDps, health, speedName, hits, damages, defences, skillList);
        }

        private static SharedItemData.ShinyStat extractShinyStat(ShinyStat stat) {
            String label = cleanText(stat.statType().displayName());
            if (label.isEmpty()) {
                return null;
            }
            String unit = stat.statType().statUnit() != null ? cleanText(stat.statType().statUnit().getDisplayName()) : "";
            String valueText = stat.value() + unit;
            return new SharedItemData.ShinyStat(label, valueText, Math.max(0, stat.shinyRerolls()));
        }

        private static List<SharedItemData.Weighting> extractWeightings(WynnItem item) {
            if (!(item instanceof IdentifiableItemProperty<?, ?> identProp)) {
                return List.of();
            }
            if (Services.ItemWeight == null) {
                return List.of();
            }
            List<SharedItemData.Weighting> result = new ArrayList<>();
            String itemName = identProp.getName();
            for (ItemWeightSource source : List.of(ItemWeightSource.NORI, ItemWeightSource.WYNNPOOL)) {
                try {
                    List<ItemWeighting> list = Services.ItemWeight.getItemWeighting(itemName, source);
                    if (list == null || list.isEmpty()) {
                        continue;
                    }
                    for (ItemWeighting weighting : list) {
                        float pct = Services.ItemWeight.calculateWeighting(weighting, identProp);
                        if (Float.isFinite(pct)) {
                            result.add(new SharedItemData.Weighting(
                                    prettyEnum(source.name()),
                                    cleanText(weighting.weightName()),
                                    pct));
                        }
                    }
                } catch (RuntimeException ignored) {
                }
            }
            result.sort(Comparator.comparing(SharedItemData.Weighting::source)
                    .thenComparing(SharedItemData.Weighting::name));
            return result;
        }

        private static List<SharedItemData.Identification> extractIdentifications(WynnItem item) {
            List<StatActualValue> actuals;
            List<StatPossibleValues> possibles;
            if (item instanceof IdentifiableItemProperty<?, ?> identProp) {
                actuals = identProp.getIdentifications();
                possibles = identProp.getPossibleValues();
            } else if (item instanceof CraftedItemProperty craftedProp) {
                actuals = craftedProp.getIdentifications();
                possibles = List.of();
            } else {
                return List.of();
            }
            if (actuals == null || actuals.isEmpty()) {
                return List.of();
            }

            Map<StatType, StatPossibleValues> possibleByType = new HashMap<>();
            if (possibles != null) {
                for (StatPossibleValues pv : possibles) {
                    if (pv != null && pv.statType() != null) {
                        possibleByType.putIfAbsent(pv.statType(), pv);
                    }
                }
            }

            List<SharedItemData.Identification> result = new ArrayList<>(actuals.size());
            for (StatActualValue stat : actuals) {
                if (stat == null || stat.statType() == null) {
                    continue;
                }
                StatType statType = stat.statType();
                int rawValue = stat.value();
                int displayed = statType.calculateAsInverted() ? -rawValue : rawValue;
                boolean positive = (displayed > 0) ^ statType.displayAsInverted();

                String sign = displayed > 0 ? "+" : "";
                String unit = statType.getUnit() != null ? cleanText(statType.getUnit().getDisplayName()) : "";
                String valueStr = sign + displayed + unit;
                String displayName = cleanText(statType.getDisplayName());

                Float roll = extractRollPercentage(stat, possibleByType.get(statType));
                result.add(new SharedItemData.Identification(displayName, valueStr, roll, positive));
            }
            return result;
        }

        private static Float extractRollPercentage(StatActualValue stat, StatPossibleValues pv) {
            if (pv != null) {
                try {
                    float pct = StatCalculator.getPercentage(stat, pv);
                    if (Float.isFinite(pct)) {
                        return pct;
                    }
                } catch (RuntimeException ignored) {
                }
            }
            CappedValue meter = stat.vanillaMeter();
            if (meter != null && !CappedValue.EMPTY.equals(meter) && meter.max() > 0) {
                float pct = (float) meter.getPercentage();
                if (Float.isFinite(pct)) {
                    return pct;
                }
            }
            return null;
        }

        private static List<SharedItemData.MajorId> extractMajorIds(WynnItem item) {
            if (!(item instanceof GearItem gearItem) || gearItem.getItemInfo() == null) {
                return List.of();
            }
            Optional<GearMajorId> majorOpt = gearItem.getItemInfo().fixedStats().majorIds();
            if (majorOpt.isEmpty()) {
                return List.of();
            }
            GearMajorId major = majorOpt.get();
            String name = cleanText(major.name());
            String desc = major.lore() != null ? cleanText(major.lore().getStringWithoutFormatting()) : "";
            if (name.isEmpty() && desc.isEmpty()) {
                return List.of();
            }
            return List.of(new SharedItemData.MajorId(name, desc));
        }

        private static List<SharedItemData.Section> extractSections(WynnItem item) {
            if (!(item instanceof MountItem mount)) {
                return List.of();
            }
            List<SharedItemData.Section> sections = new ArrayList<>();
            extractMountSections(mount, sections);
            return sections;
        }

        private static void extractMountSections(MountItem mount, List<SharedItemData.Section> sections) {
            MountInfo info = mount.getMountInfo();
            if (info == null) return;
            List<String> details = new ArrayList<>();
            if (info.potential() > 0) {
                details.add("Potential: " + info.potential());
            }
            CappedValue energy = info.currentEnergy();
            if (energy != null && energy.max() > 0) {
                details.add("Energy: " + energy.current() + "/" + energy.max());
            }
            if (!details.isEmpty()) {
                sections.add(new SharedItemData.Section("Mount", details));
            }
            Map<MountStat, CappedValue> stats = info.stats();
            if (stats != null && !stats.isEmpty()) {
                List<String> statLines = new ArrayList<>();
                for (Map.Entry<MountStat, CappedValue> entry : stats.entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    CappedValue cv = entry.getValue();
                    String statName = cleanText(entry.getKey().getName());
                    if (statName.isEmpty()) {
                        statName = prettyEnum(entry.getKey().name());
                    }
                    statLines.add(statName + ": " + cv.current() + "/" + cv.max());
                }
                if (!statLines.isEmpty()) {
                    sections.add(new SharedItemData.Section("Mount Stats", statLines));
                }
            }
        }

        private static String extractLore(WynnItem item) {
            String raw = null;
            if (item instanceof CraftedGearItem craftedGear && craftedGear.getLore() != null) {
                raw = craftedGear.getLore().getStringWithoutFormatting();
            } else if (item instanceof CraftedConsumableItem consumable) {
                raw = consumable.getLore();
            }
            String text = cleanText(raw);
            return text.isEmpty() ? null : text;
        }

        private static String prettyEnum(String raw) {
            if (raw == null || raw.isBlank()) {
                return "";
            }
            String lower = cleanText(raw).replace('_', ' ').toLowerCase(Locale.ROOT);
            if (lower.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder(lower.length());
            boolean cap = true;
            for (int i = 0; i < lower.length(); i++) {
                char c = lower.charAt(i);
                sb.append(cap ? Character.toUpperCase(c) : c);
                cap = Character.isWhitespace(c);
            }
            return sb.toString();
        }

        private static String cleanText(String text) {
            if (text == null || text.isBlank()) {
                return "";
            }
            String stripped = text.replaceAll("§.", "");
            StringBuilder sb = new StringBuilder(stripped.length());
            boolean prevSpace = false;
            for (int i = 0; i < stripped.length();) {
                int cp = stripped.codePointAt(i);
                i += Character.charCount(cp);
                if (Character.isWhitespace(cp)) {
                    if (!prevSpace) {
                        sb.append(' ');
                        prevSpace = true;
                    }
                    continue;
                }
                int type = Character.getType(cp);
                if (type == Character.CONTROL || type == Character.FORMAT || type == Character.PRIVATE_USE
                        || type == Character.SURROGATE || type == Character.UNASSIGNED || cp == 0xFFFD) {
                    continue;
                }
                sb.appendCodePoint(cp);
                prevSpace = false;
            }
            return sb.toString().trim();
        }
    }
}
