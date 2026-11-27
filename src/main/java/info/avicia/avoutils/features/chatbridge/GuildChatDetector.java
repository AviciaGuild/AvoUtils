package info.avicia.avoutils.features.chatbridge;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.PacketTextNormalizer;
import info.avicia.avoutils.core.util.UsernameResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;

/**
 * Detects player-authored guild chat lines, resolves class nicknames to real
 * Minecraft usernames via hover text, extracts any Wynntils encoded items,
 * and computes normalized dedup keys.
 */
final class GuildChatDetector {

    private static final Pattern CHAT_PATTERN = Pattern.compile(
            "^(?:<\\d+>\\s*)?([a-zA-Z0-9_][a-zA-Z0-9_ ]*[a-zA-Z0-9_]|[a-zA-Z0-9_]{3,16})\\s*:\\s*(.*)$",
            Pattern.DOTALL);
    private static final Pattern EMOJI_SHORTCODE_PATTERN = Pattern.compile(":[a-zA-Z0-9_+\\-]+:");
    private static final Pattern LEGACY_CODE_PATTERN = Pattern.compile("(?i)§[0-9A-FK-ORX]");

    private GuildChatDetector() {
    }

    static Result tryDetect(String cleaned, Component message) {
        if (cleaned == null || cleaned.isEmpty()) {
            return null;
        }

        Matcher matcher = CHAT_PATTERN.matcher(cleaned);
        if (!matcher.find()) {
            return null;
        }

        String displayedName = matcher.group(1).trim();
        String content = matcher.group(2).trim();

        String rawBody = extractRawBody(message == null ? null : message.getString());
        ItemEncodingDetector.Extraction extraction = ItemEncodingDetector.extract(rawBody);
        if (!extraction.hasItems() && content.isEmpty()) {
            return null;
        }

        String realUsername = resolveUsername(message, displayedName);
        if (realUsername == null) {
            return null;
        }

        if (!extraction.hasItems()) {
            String dedupKey = realUsername + "\u0000" + stripShortcodesForDedup(content);
            return new Result(realUsername, content, dedupKey, List.of(), List.of());
        }

        List<String> normalizedParts = normalizeItemParts(extraction.rawParts());
        List<ItemEncodingDetector.DetectedItem> items = extraction.items();
        String dedupKey = buildItemDedupKey(realUsername, normalizedParts, items);
        return new Result(realUsername, content, dedupKey, normalizedParts, items);
    }

    private static String buildItemDedupKey(
            String realUsername,
            List<String> normalizedParts,
            List<ItemEncodingDetector.DetectedItem> items
    ) {
        StringBuilder dedupParts = new StringBuilder();
        for (int i = 0; i < normalizedParts.size(); i++) {
            if (i > 0) dedupParts.append('\u001F');
            dedupParts.append(stripShortcodesForDedup(normalizedParts.get(i)));
        }
        StringBuilder dedupHashes = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) dedupHashes.append(',');
            dedupHashes.append(items.get(i).hash());
        }
        return realUsername + "\u0000" + dedupParts + "\u0000" + dedupHashes;
    }

    private static String resolveUsername(Component message, String displayedName) {
        String realUsername = UsernameResolver.resolve(message, displayedName);
        if (realUsername == null) {
            AvoUtilsMod.LOGGER.warn("[AvoUtils] [ChatBridge] Could not resolve username from '{}'", displayedName);
        }
        return realUsername;
    }

    private static String extractRawBody(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return "";
        }
        int colonIndex = rawText.indexOf(':');
        if (colonIndex < 0 || colonIndex == rawText.length() - 1) {
            return "";
        }
        return rawText.substring(colonIndex + 1);
    }

    private static List<String> normalizeItemParts(List<String> rawParts) {
        int lastIdx = rawParts.size() - 1;
        List<String> result = new ArrayList<>(rawParts.size());
        for (int i = 0; i < rawParts.size(); i++) {
            String raw = rawParts.get(i);
            String stripped = LEGACY_CODE_PATTERN.matcher(raw).replaceAll("");
            boolean hasLeadingSpace = i > 0 && !stripped.isEmpty() && Character.isWhitespace(stripped.charAt(0));
            boolean hasTrailingSpace = i < lastIdx && !stripped.isEmpty()
                    && Character.isWhitespace(stripped.charAt(stripped.length() - 1));
            String norm = PacketTextNormalizer.normalizeForParsing(raw);
            if (norm.isEmpty()) {
                result.add(i > 0 && i < lastIdx ? " " : "");
            } else {
                StringBuilder sb = new StringBuilder(norm.length() + 2);
                if (hasLeadingSpace) sb.append(' ');
                sb.append(norm);
                if (hasTrailingSpace) sb.append(' ');
                result.add(sb.toString());
            }
        }
        return List.copyOf(result);
    }

    private static String stripShortcodesForDedup(String text) {
        return EMOJI_SHORTCODE_PATTERN.matcher(text)
                .replaceAll("")
                .replaceAll("\\s+", " ")
                .trim();
    }

    record Result(
            String username,
            String content,
            String dedupKey,
            List<String> itemParts,
            List<ItemEncodingDetector.DetectedItem> detectedItems
    ) {
        boolean hasItems() {
            return !detectedItems.isEmpty();
        }
    }
}
