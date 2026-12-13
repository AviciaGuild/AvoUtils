package info.avicia.avoutils.features.allies;

import info.avicia.avoutils.core.util.PacketTextNormalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the allied guilds from Wynncraft's Diplomacy menu. */
public final class DiplomacyMenu {
    static final String GUILD = "Avicia";

    /** The allied guilds are the items of the first row, from the third column on. */
    static final int FIRST_ALLY_SLOT = 2;
    static final int LAST_ALLY_SLOT = 8;

    private static final int MAX_NAME_LENGTH = 64;

    /** "Guild Name [TAG]". The backend takes names of these characters only. */
    private static final Pattern ALLY_ITEM = Pattern.compile("^([A-Za-z0-9][A-Za-z0-9 '.\\-]*) \\[([A-Za-z]{3,4})]$");

    /** An allied guild. */
    public record Ally(String name, String tag) {}

    private DiplomacyMenu() {
    }

    /** Whether a container title is the guild's Diplomacy menu. */
    public static boolean isDiplomacyMenu(String title) {
        return PacketTextNormalizer.normalizeForParsing(title).equalsIgnoreCase(GUILD + ": Diplomacy");
    }

    /** The allied guilds, from the names of the menu's items by slot (null or blank for an empty slot). */
    public static List<Ally> parseAllies(List<String> itemNames) {
        if (itemNames == null || itemNames.size() <= LAST_ALLY_SLOT) {
            return null;
        }
        Map<String, Ally> allies = new LinkedHashMap<>();
        for (int slot = FIRST_ALLY_SLOT; slot <= LAST_ALLY_SLOT; slot++) {
            String name = PacketTextNormalizer.normalizeForParsing(itemNames.get(slot));
            if (name.isEmpty()) {
                continue;
            }
            Matcher matcher = ALLY_ITEM.matcher(name);
            if (!matcher.matches() || matcher.group(1).length() > MAX_NAME_LENGTH
                    || matcher.group(1).equalsIgnoreCase(GUILD)) {
                return null;
            }
            allies.putIfAbsent(matcher.group(1).toLowerCase(Locale.ROOT), new Ally(matcher.group(1), matcher.group(2)));
        }
        return List.copyOf(allies.values());
    }
}
