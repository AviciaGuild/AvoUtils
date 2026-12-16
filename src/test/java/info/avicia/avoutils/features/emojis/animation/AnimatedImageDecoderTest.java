package info.avicia.avoutils.features.emojis.animation;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnimatedImageDecoderTest {

    @Test
    void decodeStaticPngReturnsSingleFrame() throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        List<AnimationFrame> frames = AnimatedImageDecoder.decode(baos.toByteArray());
        assertEquals(1, frames.size());
        assertEquals(32, frames.get(0).image().getWidth()); // Scaled up to target size 32
        assertEquals(32, frames.get(0).image().getHeight());
    }

    @Test
    void scaleToTargetPreservesAspectAndCenters() {
        BufferedImage wide = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        BufferedImage scaled = AnimatedImageDecoder.scaleToTarget(wide, 32);

        assertEquals(32, scaled.getWidth());
        assertEquals(32, scaled.getHeight());
    }

    @Test
    void stitchVerticallyCreatesProperStrip() {
        List<AnimationFrame> frames = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            BufferedImage f = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            frames.add(new AnimationFrame(f, 100));
        }

        BufferedImage strip = AnimatedImageDecoder.stitchVertically(frames);
        assertEquals(32, strip.getWidth());
        assertEquals(32 * 4, strip.getHeight()); // 128px high
    }

    @Test
    void decodeEmptyReturnsEmptyList() throws Exception {
        assertTrue(AnimatedImageDecoder.decode(null).isEmpty());
        assertTrue(AnimatedImageDecoder.decode(new byte[0]).isEmpty());
    }

    @Test
    void scaleToTargetHandlesNullAndExtremeRatios() {
        assertNull(AnimatedImageDecoder.scaleToTarget(null, 32));

        BufferedImage sliver = new BufferedImage(1000, 1, BufferedImage.TYPE_INT_ARGB);
        BufferedImage scaled = AnimatedImageDecoder.scaleToTarget(sliver, 32);
        assertNotNull(scaled);
        assertEquals(32, scaled.getWidth());
        assertEquals(32, scaled.getHeight());
    }

    @Test
    void stitchVerticallyHandlesNullAndEmpty() {
        BufferedImage empty = AnimatedImageDecoder.stitchVertically(List.of());
        assertEquals(32, empty.getWidth());
        assertEquals(32, empty.getHeight());

        BufferedImage fromNull = AnimatedImageDecoder.stitchVertically(null);
        assertEquals(32, fromNull.getWidth());
        assertEquals(32, fromNull.getHeight());
    }

    @Test
    void normalizeFrameAdvancesEqualizesDisparateFrameBounds() {
        BufferedImage frame0 = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        frame0.setRGB(18, 10, 0xFFFF0000); // Frame 0 extends to x = 18

        BufferedImage frame1 = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        frame1.setRGB(27, 15, 0xFF00FF00); // Frame 1 extends to x = 27 (widest)

        BufferedImage frame2 = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        frame2.setRGB(12, 5, 0xFF0000FF);  // Frame 2 extends to x = 12

        List<AnimationFrame> frames = List.of(
                new AnimationFrame(frame0, 100),
                new AnimationFrame(frame1, 100),
                new AnimationFrame(frame2, 100)
        );

        BufferedImage stitched = AnimatedImageDecoder.stitchVertically(frames);

        // Verify that for all 3 frames, the rightmost column with alpha > 0 is exactly column 27
        for (int f = 0; f < 3; f++) {
            int yOffset = f * 32;
            int rightmostWithAlpha = -1;
            for (int x = 31; x >= 0; x--) {
                for (int y = 0; y < 32; y++) {
                    int alpha = (stitched.getRGB(x, yOffset + y) >> 24) & 0xFF;
                    if (alpha > 0) {
                        rightmostWithAlpha = x;
                        break;
                    }
                }
                if (rightmostWithAlpha != -1) break;
            }
            assertEquals(27, rightmostWithAlpha, "Frame " + f + " must have rightmost column 27");
        }

        // Verify the anchor pixel has alpha = 1 (imperceptible)
        assertEquals(1, (stitched.getRGB(27, 0) >> 24) & 0xFF, "Frame 0 anchor pixel alpha");
        assertEquals(255, (stitched.getRGB(27, 32 + 15) >> 24) & 0xFF, "Frame 1 natural pixel alpha");
        assertEquals(1, (stitched.getRGB(27, 64) >> 24) & 0xFF, "Frame 2 anchor pixel alpha");
    }

    @Test
    void normalizeFrameAdvancesEdgeCases() {
        assertFalse(AnimatedImageDecoder.normalizeFrameAdvances(null, 2));
        assertFalse(AnimatedImageDecoder.normalizeFrameAdvances(new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB), 1));

        // Completely transparent sheet
        BufferedImage transparentSheet = new BufferedImage(32, 64, BufferedImage.TYPE_INT_ARGB);
        assertFalse(AnimatedImageDecoder.normalizeFrameAdvances(transparentSheet, 2));

        // Already normalized sheet
        BufferedImage alreadyNormalized = new BufferedImage(32, 64, BufferedImage.TYPE_INT_ARGB);
        alreadyNormalized.setRGB(25, 5, 0xFFFF0000);
        alreadyNormalized.setRGB(25, 32 + 5, 0xFF00FF00);
        assertFalse(AnimatedImageDecoder.normalizeFrameAdvances(alreadyNormalized, 2));
    }

    @Test
    void capFramesKeepsLongAnimationsSmoothAndPreservesExactTotalDuration() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);

        // 171 frames at 30ms (~5.13s, like :agajam:) fits completely within MAX_FRAMES without dropping frames
        List<AnimationFrame> agajam171 = new ArrayList<>(171);
        for (int i = 0; i < 171; i++) {
            agajam171.add(new AnimationFrame(img, 30));
        }
        List<AnimationFrame> uncapped = AnimatedImageDecoder.capFrames(agajam171, AnimatedImageDecoder.MAX_FRAMES);
        assertEquals(171, uncapped.size());
        assertTrue(uncapped.stream().allMatch(f -> f.delayMs() == 30));

        // 256 frames at 20ms (5.12s) downsamples to MAX_FRAMES while preserving exact 5120ms duration
        List<AnimationFrame> agajam256 = new ArrayList<>(256);
        for (int i = 0; i < 256; i++) {
            agajam256.add(new AnimationFrame(img, 20));
        }
        List<AnimationFrame> sampled = AnimatedImageDecoder.capFrames(agajam256, AnimatedImageDecoder.MAX_FRAMES);
        assertEquals(AnimatedImageDecoder.MAX_FRAMES, sampled.size());
        int totalDuration = sampled.stream().mapToInt(AnimationFrame::delayMs).sum();
        assertEquals(256 * 20, totalDuration);
        assertTrue(sampled.stream().allMatch(f -> f.delayMs() <= 40),
                "Downsampled 5.12s animation should keep frame delays <= 40ms (>= 25 FPS)");
    }

    @Test
    void capFramesPreservesPauseFramesAcrossVariableDelays() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        // 6 frames where odd (dropped) index 3 is a 500ms pause; capping to 3 buckets [0,2), [2,4), [4,6)
        List<AnimationFrame> variable = List.of(
                new AnimationFrame(img, 20),
                new AnimationFrame(img, 20),
                new AnimationFrame(img, 20),
                new AnimationFrame(img, 500),
                new AnimationFrame(img, 20),
                new AnimationFrame(img, 20)
        );

        List<AnimationFrame> capped = AnimatedImageDecoder.capFrames(variable, 3);
        assertEquals(3, capped.size());
        assertEquals(40, capped.get(0).delayMs());
        assertEquals(520, capped.get(1).delayMs());
        assertEquals(40, capped.get(2).delayMs());
        assertEquals(600, capped.stream().mapToInt(AnimationFrame::delayMs).sum());

        assertTrue(AnimatedImageDecoder.capFrames(null, 10).isEmpty());
        assertTrue(AnimatedImageDecoder.capFrames(List.of(), 10).isEmpty());
        assertTrue(AnimatedImageDecoder.capFrames(variable, 0).isEmpty());
    }

    @Test
    void sanitizeShaderAlphaNudges253And254To255AndPreservesOtherAlphas() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 0x00112233);    // alpha 0 -> unchanged
        img.setRGB(1, 0, 0x01000000);    // alpha 1 (advance anchor) -> unchanged
        img.setRGB(2, 0, 0x80445566);    // alpha 128 -> unchanged
        img.setRGB(3, 0, 0xFC778899);    // alpha 252 -> unchanged
        img.setRGB(31, 31, 0xFD779EBB);  // alpha 253 (like :huh:) -> alpha 255, same RGB
        img.setRGB(31, 0, 0xFEA35B69);   // alpha 254 (disableShadow) -> alpha 255, same RGB
        img.setRGB(4, 0, 0xFFABCDEF);    // alpha 255 -> unchanged

        BufferedImage sanitized = AnimatedImageDecoder.sanitizeShaderAlpha(img);
        assertNotSame(img, sanitized);
        assertEquals(0x00000000, sanitized.getRGB(0, 0) & 0xFF000000);
        assertEquals(0x01000000, sanitized.getRGB(1, 0));
        assertEquals(0x80445566, sanitized.getRGB(2, 0));
        assertEquals(0xFC778899, sanitized.getRGB(3, 0));
        assertEquals(0xFF779EBB, sanitized.getRGB(31, 31));
        assertEquals(0xFFA35B69, sanitized.getRGB(31, 0));
        assertEquals(0xFFABCDEF, sanitized.getRGB(4, 0));

        // Second pass finds nothing to change and returns the same instance
        assertSame(sanitized, AnimatedImageDecoder.sanitizeShaderAlpha(sanitized));
    }

    @Test
    void sanitizeShaderAlphaHandlesNullOpaqueAndIndexedImages() {
        assertNull(AnimatedImageDecoder.sanitizeShaderAlpha(null));

        BufferedImage opaque = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        assertSame(opaque, AnimatedImageDecoder.sanitizeShaderAlpha(opaque));

        // Indexed PNG whose palette only has alpha 253 (no alpha 255 entry for that color)
        byte[] r = {0, (byte) 119};
        byte[] g = {0, (byte) 158};
        byte[] b = {0, (byte) 187};
        byte[] a = {0, (byte) 253};
        IndexColorModel icm = new IndexColorModel(8, 2, r, g, b, a);
        BufferedImage indexed = new BufferedImage(32, 32, BufferedImage.TYPE_BYTE_INDEXED, icm);
        indexed.getRaster().setSample(31, 31, 0, 1);

        BufferedImage sanitized = AnimatedImageDecoder.sanitizeShaderAlpha(indexed);
        assertNotSame(indexed, sanitized);
        assertEquals(0xFF779EBB, sanitized.getRGB(31, 31));
    }

    @Test
    void decodeSanitizesSentinelAlphaPixelsInStaticPng() throws Exception {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(31, 31, 0xFD779EBB); // exact :huh: corner pixel (a=253)
        img.setRGB(10, 10, 0xFE123456); // a=254
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        List<AnimationFrame> frames = AnimatedImageDecoder.decode(baos.toByteArray());
        assertEquals(1, frames.size());
        assertEquals(0xFF779EBB, frames.get(0).image().getRGB(31, 31));
        assertEquals(0xFF123456, frames.get(0).image().getRGB(10, 10));
    }
}
