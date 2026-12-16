package info.avicia.avoutils.features.emojis;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import info.avicia.avoutils.core.config.ModConfig;
import info.avicia.avoutils.features.emojis.EmojiDownloader.AnimationCacheEntry;
import info.avicia.avoutils.features.emojis.animation.AnimatedImageDecoder;
import info.avicia.avoutils.features.emojis.animation.AnimationMeta;
import info.avicia.avoutils.features.emojis.models.FontConfig;
import info.avicia.avoutils.features.emojis.models.FontProvider;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiFeatureTest {

    @TempDir
    Path tempDir;

    @Test
    void safeNameForLowercasesAndReplacesInvalidCharacters() {
        assertEquals("hello_world_", EmojiPackWriter.safeNameFor("Hello World!"));
        assertEquals("cupboi", EmojiPackWriter.safeNameFor("CupBoi"));
    }

    @Test
    void safeNameForKeepsAllowedCharacters() {
        assertEquals("a.b-c_d", EmojiPackWriter.safeNameFor("a.b-c_d"));
    }

    @Test
    void safeNameForMapsDisambiguatedTildeDistinctFromUnderscore() {
        assertEquals("huh-1", EmojiPackWriter.safeNameFor("huh~1"));
        assertEquals("huh_1", EmojiPackWriter.safeNameFor("huh_1"));
        assertEquals("avohmm-2", EmojiPackWriter.safeNameFor("avoHMM~2"));
    }

    @Test
    void currentPackFormatMatchesTheGamesVersionFile() throws IOException {
        // What the client does at startup; reads version.json from the Minecraft jar
        SharedConstants.tryDetectVersion();

        try (InputStream in = SharedConstants.class.getResourceAsStream("/version.json")) {
            assertNotNull(in);
            JsonObject version = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            int expected = version.getAsJsonObject("pack_version").get("resource_major").getAsInt();
            assertEquals(expected, EmojiPackWriter.currentPackFormat());
        }
    }

    @Test
    void buildTrieCombinesStandardAndCustomEmojis() {
        Map<String, String> standard = new HashMap<>();
        standard.put(":smile:", "PUA-1");
        Map<String, String> custom = new HashMap<>();
        custom.put(":avicia:", "PUA-2");

        EmojiTrie trie = EmojiFeature.buildTrie(standard, custom);

        assertEquals("PUA-1", trie.search(":smile:", 0, 7));
        assertEquals("PUA-2", trie.search(":avicia:", 0, 8));
        assertFalse(trie.isEmpty());
    }

    @Test
    void getAnimatedFrameCodePointReturnsBaseWhenDisabled() {
        TwemojiManager twemojiManager = new TwemojiManager(tempDir, 75);
        EmojiFeature feature = new EmojiFeature(twemojiManager, tempDir, 75);
        ModConfig config = new ModConfig();
        feature.setConfig(config);

        int baseCp = EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT;
        AnimationMeta meta = new AnimationMeta(baseCp, new int[]{100, 100});
        feature.getAnimatedEmojis().put(baseCp, meta);

        // Disabled via emojiEnabled = false
        config.emojiEnabled = false;
        assertEquals(baseCp, feature.getAnimatedFrameCodePoint(baseCp));

        // Disabled when config is null
        feature.setConfig(null);
        assertEquals(baseCp, feature.getAnimatedFrameCodePoint(baseCp));
    }

    @Test
    void getAnimatedFrameCodePointResolvesFrameOffsetWhenEnabled() {
        TwemojiManager twemojiManager = new TwemojiManager(tempDir, 75);
        EmojiFeature feature = new EmojiFeature(twemojiManager, tempDir, 75);
        ModConfig config = new ModConfig();
        config.emojiEnabled = true;
        feature.setConfig(config);

        int baseCp = EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT + 0x10;
        AnimationMeta meta = new AnimationMeta(baseCp, new int[]{100, 100, 100});
        feature.getAnimatedEmojis().put(baseCp, meta);

        int activeCp = feature.getAnimatedFrameCodePoint(baseCp);
        assertTrue(activeCp >= baseCp && activeCp <= baseCp + 2);

        // Non-animated codepoints pass through unchanged
        int nonAnimated = EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT + 0x50;
        assertEquals(nonAnimated, feature.getAnimatedFrameCodePoint(nonAnimated));
    }

    @Test
    void writeFontJsonWritesDedicatedEmojiFontAndDeletesLegacyDefaultJson() throws IOException {
        TwemojiManager twemojiManager = new TwemojiManager(tempDir, 75);
        EmojiFeature feature = new EmojiFeature(twemojiManager, tempDir, 75);

        int staticCp = EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT;
        int animCp = EmojiFeature.CUSTOM_EMOJI_BASE_CODEPOINT + 1;

        feature.getCustomEmojis().put(":static:", Character.toString(staticCp));
        feature.getCustomEmojis().put(":party:", Character.toString(animCp));

        // Register :party: with 3 frames
        AnimationMeta animMeta = new AnimationMeta(animCp, new int[]{50, 50, 50});
        feature.getAnimatedEmojis().put(animCp, animMeta);

        // Pre-seed a legacy assets/minecraft/font/default.json from an older install
        Path legacyDefaultPath = tempDir.resolve(EmojiPackWriter.LEGACY_DEFAULT_FONT_JSON_PATH);
        Files.createDirectories(legacyDefaultPath.getParent());
        Files.writeString(legacyDefaultPath, "{\"providers\":[]}", StandardCharsets.UTF_8);

        boolean changed = feature.writeFontJsonForTesting();
        assertTrue(changed);
        assertFalse(Files.exists(legacyDefaultPath));

        Path fontJsonPath = tempDir.resolve(EmojiPackWriter.EMOJI_FONT_JSON_PATH);
        assertTrue(Files.exists(fontJsonPath));

        // Writing again with no changes returns false, unless a legacy default.json reappears
        assertFalse(feature.writeFontJsonForTesting());
        Files.writeString(legacyDefaultPath, "{\"providers\":[]}", StandardCharsets.UTF_8);
        assertTrue(feature.writeFontJsonForTesting());
        assertFalse(Files.exists(legacyDefaultPath));

        String json = Files.readString(fontJsonPath, StandardCharsets.UTF_8);
        FontConfig parsed = new Gson().fromJson(json, FontConfig.class);
        assertNotNull(parsed);
        assertEquals(2, parsed.providers.size());

        FontProvider staticProvider = parsed.providers.stream()
                .filter(p -> p.file.equals("avoutils:font/static.png"))
                .findFirst().orElseThrow();
        assertEquals(1, staticProvider.chars.size());
        assertEquals(Character.toString(staticCp), staticProvider.chars.get(0));

        FontProvider animProvider = parsed.providers.stream()
                .filter(p -> p.file.equals("avoutils:font/party.png"))
                .findFirst().orElseThrow();
        assertEquals(3, animProvider.chars.size());
        assertEquals(Character.toString(animCp), animProvider.chars.get(0));
        assertEquals(Character.toString(animCp + 1), animProvider.chars.get(1));
        assertEquals(Character.toString(animCp + 2), animProvider.chars.get(2));
    }

    @Test
    void manifestSavesAndLoadsCorrectly() {
        TwemojiManager twemojiManager = new TwemojiManager(tempDir, 75);
        EmojiFeature feature = new EmojiFeature(twemojiManager, tempDir, 75);

        Map<String, String> urls = new HashMap<>();
        urls.put("Avicia", "https://example.com/avicia.png");
        urls.put("party", "https://example.com/party.gif");

        EmojiDownloader.EmojiManifest manifest = new EmojiDownloader.EmojiManifest("abc123hash", urls);
        feature.saveManifestForTesting(manifest);

        assertTrue(Files.exists(feature.getManifestPath()));

        EmojiDownloader.EmojiManifest loaded = feature.loadManifestForTesting();
        assertNotNull(loaded);
        assertEquals("abc123hash", loaded.hash());
        assertEquals(2, loaded.urls().size());
        assertEquals("https://example.com/avicia.png", loaded.urls().get("Avicia"));
        assertEquals("https://example.com/party.gif", loaded.urls().get("party"));
    }

    @Test
    void matchShortcodesDeduplicatesStandardAndCustomOverlap() {
        Set<String> custom = Set.of(":fire:", ":custom_star:");
        Set<String> standard = Set.of(":fire:", ":star:");

        List<String> matches = EmojiAutocomplete.matchShortcodes(custom, standard, ":");
        assertEquals(3, matches.size());
        assertTrue(matches.contains(":fire:"));
        assertTrue(matches.contains(":custom_star:"));
        assertTrue(matches.contains(":star:"));
        // Assert :fire: is only present once
        assertEquals(1, matches.stream().filter(s -> s.equals(":fire:")).count());
    }

    @Test
    void animationCacheStalenessUsesSourceFrameCountWithoutMagicCapNumbers() throws IOException {
        Path animJsonPath = tempDir.resolve("assets/avoutils/animations.json");
        Files.createDirectories(animJsonPath.getParent());

        // Legacy animations.json format (before sourceFrameCount existed)
        String legacyJson = """
                {
                  "agajam": {
                    "frameCount": 30,
                    "frameDelays": [171, 171, 171]
                  }
                }
                """;
        Files.writeString(animJsonPath, legacyJson, StandardCharsets.UTF_8);

        EmojiDownloader downloader = new EmojiDownloader(tempDir);
        downloader.loadAnimationCache();

        AnimationCacheEntry legacyAgajam = downloader.animationCache().get("agajam");
        assertNotNull(legacyAgajam);
        assertEquals(0, legacyAgajam.sourceFrameCount());
        // Missing sourceFrameCount -> stale so it refreshes once and records true sourceFrameCount
        assertTrue(EmojiDownloader.isAnimationCacheStale(legacyAgajam, AnimatedImageDecoder.MAX_FRAMES));

        // Uncapped 30-frame emote (sourceFrameCount = 30, frameCount = 30):
        // stays valid even if targetMaxFrames increases or decreases above 30
        int[] delays30 = new int[30];
        Arrays.fill(delays30, 20);
        downloader.animationCache().put("pandawave", new AnimationCacheEntry(30, delays30, 30));

        // Capped 256-frame emote (sourceFrameCount = 256, frameCount = 180):
        // valid at 180, stale if cap changes up (e.g. 240) or down (e.g. 120)
        int[] delays180 = new int[180];
        Arrays.fill(delays180, 28);
        downloader.animationCache().put("agajam", new AnimationCacheEntry(180, delays180, 256));
        downloader.saveAnimationCache();

        EmojiDownloader reloaded = new EmojiDownloader(tempDir);
        reloaded.loadAnimationCache();

        AnimationCacheEntry pandawave = reloaded.animationCache().get("pandawave");
        AnimationCacheEntry agajam = reloaded.animationCache().get("agajam");
        assertNotNull(pandawave);
        assertNotNull(agajam);

        assertFalse(EmojiDownloader.isAnimationCacheStale(pandawave, 180));
        assertFalse(EmojiDownloader.isAnimationCacheStale(pandawave, 300));
        assertTrue(EmojiDownloader.isAnimationCacheStale(pandawave, 20));

        assertFalse(EmojiDownloader.isAnimationCacheStale(agajam, 180));
        assertTrue(EmojiDownloader.isAnimationCacheStale(agajam, 240));
        assertTrue(EmojiDownloader.isAnimationCacheStale(agajam, 120));
        assertFalse(EmojiDownloader.isAnimationCacheStale(null, 180));
    }

    @Test
    void downloadChangedRepairsCachedStaticAndAnimatedShaderSentinelPixelsLocally() throws IOException {
        Path texturesDir = tempDir.resolve("assets/avoutils/textures/font");
        Files.createDirectories(texturesDir);

        // Pre-seed cached static :huh: with alpha=253 at bottom-right corner (31, 31)
        BufferedImage huh = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        huh.setRGB(31, 31, 0xFD779EBB);
        Path huhPath = texturesDir.resolve("huh.png");
        ImageIO.write(huh, "png", huhPath.toFile());

        // Pre-seed cached 2-frame animated sheet with alpha=253 on frame 1's corner
        BufferedImage anim = new BufferedImage(32, 64, BufferedImage.TYPE_INT_ARGB);
        anim.setRGB(31, 0, 0xFFFF0000);
        anim.setRGB(31, 63, 0xFD112233);
        Path animPath = texturesDir.resolve("spin.png");
        ImageIO.write(anim, "png", animPath.toFile());

        EmojiDownloader downloader = new EmojiDownloader(tempDir);
        downloader.animationCache().put("spin", new AnimationCacheEntry(2, new int[]{100, 100}, 2));

        Map<String, String> urls = Map.of(
                "huh", "https://example.invalid/huh.png?size=32",
                "spin", "https://example.invalid/spin.gif?size=32"
        );

        // First run repairs both cached PNGs in place without touching the network
        EmojiDownloader.Downloads first = downloader.downloadChanged(urls, urls, texturesDir);
        assertTrue(first.anyNewImage());
        assertEquals(Set.of("huh", "spin"), first.readyEmojis());

        BufferedImage repairedHuh = ImageIO.read(huhPath.toFile());
        assertEquals(0xFF779EBB, repairedHuh.getRGB(31, 31));

        BufferedImage repairedAnim = ImageIO.read(animPath.toFile());
        assertEquals(0xFF112233, repairedAnim.getRGB(31, 63));

        // Second run is a no-op (no unnecessary rewrites or resource pack reloads)
        EmojiDownloader.Downloads second = downloader.downloadChanged(urls, urls, texturesDir);
        assertFalse(second.anyNewImage());
        assertEquals(Set.of("huh", "spin"), second.readyEmojis());
    }
}
