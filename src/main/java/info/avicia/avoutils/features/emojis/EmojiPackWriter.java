package info.avicia.avoutils.features.emojis;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import info.avicia.avoutils.features.emojis.animation.AnimationMeta;
import info.avicia.avoutils.features.emojis.models.FontConfig;
import info.avicia.avoutils.features.emojis.models.FontProvider;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Writes the emoji resource pack: its pack.mcmeta, and the font JSON that maps code points to emoji images. */
final class EmojiPackWriter {
    static final String EMOJI_FONT_JSON_PATH = "assets/avoutils/font/emojis.json";
    static final String LEGACY_DEFAULT_FONT_JSON_PATH = "assets/minecraft/font/default.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern SAFE_NAME_PATTERN = Pattern.compile("[^a-zA-Z0-9_.-]");

    private final Path packDir;
    private final int packFormat;

    EmojiPackWriter(Path packDir, int packFormat) {
        this.packDir = packDir;
        this.packFormat = packFormat;
    }

    // ── Resource pack structure ──────────────────────────────────────────

    void createResourcePackStructure() throws IOException {
        Path mcmetaPath = packDir.resolve("pack.mcmeta");
        boolean needsUpdate = true;

        if (Files.exists(mcmetaPath)) {
            try {
                String raw = Files.readString(mcmetaPath, StandardCharsets.UTF_8);
                JsonObject rootObj = JsonParser.parseString(raw).getAsJsonObject();
                int existingFormat = rootObj.getAsJsonObject("pack").get("pack_format").getAsInt();
                if (existingFormat == packFormat) {
                    needsUpdate = false;
                }
            } catch (Exception ignored) {
            }
        }

        if (needsUpdate) {
            Files.createDirectories(packDir);
            PackMetadata pack = new PackMetadata(PackInfo.uniform(packFormat, "Dynamic emojis for AvoUtils"));
            Files.writeString(mcmetaPath, GSON.toJson(pack));
        }
    }

    boolean writeFontJson(Map<String, String> customEmojis, Map<Integer, AnimationMeta> animatedEmojis,
                          TwemojiManager twemojiManager) throws IOException {
        Path emojiFontPath = packDir.resolve(EMOJI_FONT_JSON_PATH);
        Files.createDirectories(emojiFontPath.getParent());

        // Remove legacy minecraft:default override written by earlier versions.
        boolean removedLegacy = Files.deleteIfExists(packDir.resolve(LEGACY_DEFAULT_FONT_JSON_PATH));

        FontConfig emojiFontConfig = new FontConfig();

        synchronized (customEmojis) {
            List<Map.Entry<String, String>> sortedEntries = new ArrayList<>(customEmojis.entrySet());
            sortedEntries.sort(Map.Entry.comparingByKey());

            for (Map.Entry<String, String> entry : sortedEntries) {
                String fullTrigger = entry.getKey();
                String name = fullTrigger.substring(1, fullTrigger.length() - 1);
                String safeName = safeNameFor(name);
                String unicodeStr = entry.getValue();
                int baseCp = unicodeStr.codePointAt(0);

                FontProvider provider = new FontProvider();
                provider.file = "avoutils:font/" + safeName + ".png";

                AnimationMeta anim = animatedEmojis.get(baseCp);
                if (anim != null && anim.frameCount() > 1) {
                    for (int f = 0; f < anim.frameCount(); f++) {
                        provider.chars.add(Character.toString(baseCp + f));
                    }
                } else {
                    provider.chars.add(unicodeStr);
                }
                emojiFontConfig.providers.add(provider);
            }
        }

        FontConfig standardConfig = twemojiManager.standardFontConfig;
        if (standardConfig != null && standardConfig.providers != null) {
            for (FontProvider prov : standardConfig.providers) {
                FontProvider emojiProv = new FontProvider();
                emojiProv.type = prov.type;
                emojiProv.file = prov.file;
                emojiProv.ascent = prov.ascent;
                emojiProv.height = prov.height;

                Map<Integer, String> charToPua = twemojiManager.standardCharToPua;
                for (String row : prov.chars) {
                    StringBuilder sbEmoji = new StringBuilder();
                    int i = 0;
                    while (i < row.length()) {
                        int codePoint = row.codePointAt(i);
                        int charCount = Character.charCount(codePoint);
                        if (codePoint > 32) {
                            String puaStr = charToPua.get(codePoint);
                            if (puaStr != null) {
                                sbEmoji.append(puaStr);
                            } else {
                                sbEmoji.append('\u0000');
                            }
                        } else {
                            sbEmoji.append(row, i, i + charCount);
                        }
                        i += charCount;
                    }
                    emojiProv.chars.add(sbEmoji.toString());
                }
                emojiFontConfig.providers.add(emojiProv);
            }
        }

        String newJson = GSON.toJson(emojiFontConfig);
        boolean contentChanged = true;
        if (Files.exists(emojiFontPath)) {
            try {
                String existing = Files.readString(emojiFontPath, StandardCharsets.UTF_8);
                if (existing.equals(newJson)) {
                    contentChanged = false;
                }
            } catch (Exception ignored) {
            }
        }

        if (contentChanged) {
            Path tempPath = emojiFontPath.resolveSibling("emojis.json.tmp");
            try {
                Files.writeString(tempPath, newJson, StandardCharsets.UTF_8);
                Files.move(tempPath, emojiFontPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                try {
                    Files.deleteIfExists(tempPath);
                } catch (Exception ignored) {
                }
            }
        }
        return contentChanged || removedLegacy;
    }

    /*
     * Sanitizes an emoji name for use as a resource-pack file name.
     * Maps Discord's duplicate-disambiguation tilde (~) to '-' (disallowed in Discord emoji names)
     * so disambiguated names like "huh~1" never collide on disk with names like "huh_1".
     */
    static String safeNameFor(String name) {
        String normalized = name.replace('~', '-');
        return SAFE_NAME_PATTERN.matcher(normalized).replaceAll("_").toLowerCase(Locale.ROOT);
    }

    // ── Pack format resolution ───────────────────────────────────────────

    static int resolvePackFormat() {
        try {
            return currentPackFormat();
        } catch (IllegalStateException e) {
            // The game version isn't set yet; 104 is 26.4's resource pack format
            return 104;
        }
    }

    /**
     * The running game's resource pack format.
     */
    static int currentPackFormat() {
        return SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES).major();
    }

    // ── pack.mcmeta structures ───────────────────────────────────────────

    private record PackMetadata(PackInfo pack) {
    }

    private record PackInfo(int pack_format, int min_format, int max_format, String description) {
        static PackInfo uniform(int format, String description) {
            return new PackInfo(format, format, format, description);
        }
    }
}

