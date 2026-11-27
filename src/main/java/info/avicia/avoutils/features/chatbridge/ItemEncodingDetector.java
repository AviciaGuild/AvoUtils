package info.avicia.avoutils.features.chatbridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java detector for Wynntils Artemis item-encoding strings inside raw chat text.
 *
 * Wynntils encodes item bytes into Supplementary Private Use Area-A ({@code U+F0000..U+FFFFD})
 * and SPUA-B ({@code U+100000..U+10FFFD}), optionally followed by {@code "Crafted Name"}.
 * Runs shorter than {@link #MIN_ITEM_CODEPOINTS} are ignored so short Wynncraft banner/rank
 * glyphs can never produce false positives.
 */
public final class ItemEncodingDetector {

    public static final int MIN_ITEM_CODEPOINTS = 6;
    public static final int MAX_ITEMS = 4;

    private static final Pattern ENCODED_ITEM_PATTERN = Pattern.compile(
            "(?<data>(?:[\\x{F0000}-\\x{FFFFD}]|[\\x{100000}-\\x{10FFFD}])+)(?:\\s+\"(?<name>[^\"\\r\\n]{1,64})\")?");

    // Wynncraft soft-wraps long chat messages with \n followed by legacy formatting codes,
    // spaces, BMP PUA prefix glyphs (U+E000..U+F8FF), and Wynncraft plane 12-13 glyphs (U+C0000..U+DFFFF).
    private static final Pattern SOFT_WRAP_PATTERN = Pattern.compile(
            "\\r?\\n(?:§.|[\\uE000-\\uF8FF]|[\\x{C0000}-\\x{DFFFF}]|[ \\t])*");

    private ItemEncodingDetector() {
    }

    public record DetectedItem(String encodedData, String craftedName, String hash) {
        public String fallbackLabel() {
            return (craftedName != null && !craftedName.isBlank()) ? "[" + craftedName.trim() + "]" : "[Shared Item]";
        }
    }

    public record Extraction(List<String> rawParts, List<DetectedItem> items) {
        public boolean hasItems() {
            return !items.isEmpty();
        }
    }

    /**
     * Unwraps Wynncraft soft line breaks so an encoded item spanning multiple chat lines
     * stays contiguous. Wraps sitting directly between two SPUA item-encoding code points
     * are collapsed to empty string; all other wraps collapse to a single space.
     */
    static String unwrapSoftWraps(String rawText) {
        if (rawText == null || rawText.indexOf('\n') == -1) {
            return rawText == null ? "" : rawText;
        }
        Matcher matcher = SOFT_WRAP_PATTERN.matcher(rawText);
        if (!matcher.find()) {
            return rawText;
        }
        StringBuilder out = new StringBuilder(rawText.length());
        int lastEnd = 0;
        do {
            int start = matcher.start();
            int end = matcher.end();
            out.append(rawText, lastEnd, start);

            boolean beforeIsItemCp = start > 0 && isItemEncodingCodePoint(rawText.codePointBefore(start));
            boolean afterIsItemCp = end < rawText.length() && isItemEncodingCodePoint(rawText.codePointAt(end));
            if (!(beforeIsItemCp && afterIsItemCp)) {
                out.append(' ');
            }
            lastEnd = end;
        } while (matcher.find());
        out.append(rawText, lastEnd, rawText.length());
        return out.toString();
    }

    /**
     * Extracts up to {@link #MAX_ITEMS} qualifying Wynntils encoded items from {@code rawText}.
     * Returns {@code rawParts} of length {@code items.size() + 1} interleaving literal text
     * segments around each extracted item. Any qualifying items past {@link #MAX_ITEMS} are
     * replaced inline with their fallback label in the trailing text part.
     */
    public static Extraction extract(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return new Extraction(List.of(""), List.of());
        }

        String unwrapped = unwrapSoftWraps(rawText);
        Matcher matcher = ENCODED_ITEM_PATTERN.matcher(unwrapped);

        List<String> parts = new ArrayList<>();
        List<DetectedItem> items = new ArrayList<>();
        StringBuilder currentPart = new StringBuilder();
        int lastEnd = 0;

        while (matcher.find()) {
            String data = matcher.group("data");
            int cpCount = data.codePointCount(0, data.length());
            if (cpCount < MIN_ITEM_CODEPOINTS) {
                continue;
            }

            currentPart.append(unwrapped, lastEnd, matcher.start());
            String craftedName = matcher.group("name");
            if (craftedName != null) {
                craftedName = craftedName.trim();
                if (craftedName.isEmpty()) {
                    craftedName = null;
                }
            }

            if (items.size() < MAX_ITEMS) {
                parts.add(currentPart.toString());
                currentPart.setLength(0);
                items.add(new DetectedItem(data, craftedName, hashEncodedItem(data, craftedName)));
            } else {
                DetectedItem overflow = new DetectedItem(data, craftedName, "");
                currentPart.append(overflow.fallbackLabel());
            }
            lastEnd = matcher.end();
        }

        currentPart.append(unwrapped, lastEnd, unwrapped.length());
        parts.add(currentPart.toString());

        if (items.isEmpty()) {
            return new Extraction(List.of(unwrapped), List.of());
        }
        return new Extraction(List.copyOf(parts), List.copyOf(items));
    }

    static boolean isItemEncodingCodePoint(int codePoint) {
        return (codePoint >= 0xF0000 && codePoint <= 0xFFFFD)
                || (codePoint >= 0x100000 && codePoint <= 0x10FFFD);
    }

    static String hashEncodedItem(String encodedData, String craftedName) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(encodedData.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            if (craftedName != null) {
                digest.update(craftedName.getBytes(StandardCharsets.UTF_8));
            }
            byte[] full = digest.digest();
            return HexFormat.of().formatHex(full, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
