package info.avicia.avoutils.features.emojis.animation;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Unified decoder for animated and static emoji image formats (GIF, APNG, PNG).
 */
public final class AnimatedImageDecoder {

    public static final int TARGET_SIZE = 32;
    public static final int MAX_FRAMES = 180;

    public record DecodedAnimation(List<AnimationFrame> frames, int sourceFrameCount) {
    }

    private AnimatedImageDecoder() {}

    public static List<AnimationFrame> decode(byte[] data) throws IOException {
        return decodeAnimation(data).frames();
    }

    public static DecodedAnimation decodeAnimation(byte[] data) throws IOException {
        if (data == null || data.length == 0) {
            return new DecodedAnimation(List.of(), 0);
        }

        List<AnimationFrame> rawFrames;
        if (GifDecoder.isGif(data)) {
            rawFrames = GifDecoder.decode(data);
        } else if (ApngDecoder.isApng(data)) {
            rawFrames = ApngDecoder.decode(data);
        } else {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
            if (img != null) {
                rawFrames = List.of(new AnimationFrame(img, 100));
            } else {
                return new DecodedAnimation(List.of(), 0);
            }
        }

        if (rawFrames.isEmpty()) {
            return new DecodedAnimation(List.of(), 0);
        }

        int sourceFrameCount = rawFrames.size();

        // Apply frame limit downsampling if necessary
        List<AnimationFrame> cappedFrames = capFrames(rawFrames, MAX_FRAMES);

        // Resize frames to target size (32x32) if needed and sanitize Wynncraft shader sentinel alphas
        List<AnimationFrame> scaledFrames = new ArrayList<>(cappedFrames.size());
        for (AnimationFrame frame : cappedFrames) {
            BufferedImage scaled = scaleToTarget(frame.image(), TARGET_SIZE);
            scaledFrames.add(new AnimationFrame(sanitizeShaderAlpha(scaled), frame.delayMs()));
        }

        return new DecodedAnimation(scaledFrames, sourceFrameCount);
    }

    /**
     * Nudges pixel alpha values reserved as sentinel markers by Wynncraft's text shaders up to
     * {@code 255}: {@code 253} triggers fullscreen transition corner-snapping in
     * {@code transition.glsl}, and {@code 254} discards glyph drop shadows in {@code text.glsl}.
     *
     * @return the original {@code image} reference if no pixels needed adjustment, or a sanitized
     *         {@code TYPE_INT_ARGB} copy if any pixel had alpha {@code 253} or {@code 254}
     */
    public static BufferedImage sanitizeShaderAlpha(BufferedImage image) {
        if (image == null || !image.getColorModel().hasAlpha()) {
            return image;
        }

        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        boolean modified = false;
        for (int i = 0; i < pixels.length; i++) {
            int alpha = (pixels[i] >>> 24) & 0xFF;
            if (alpha == 253 || alpha == 254) {
                pixels[i] = (pixels[i] & 0x00FFFFFF) | 0xFF000000;
                modified = true;
            }
        }
        if (!modified) {
            return image;
        }

        BufferedImage sanitized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        sanitized.setRGB(0, 0, width, height, pixels, 0, width);
        return sanitized;
    }

    /**
     * Stitches multiple frames vertically into a single sprite sheet image.
     */
    public static BufferedImage stitchVertically(List<AnimationFrame> frames) {
        if (frames == null || frames.isEmpty()) {
            return new BufferedImage(TARGET_SIZE, TARGET_SIZE, BufferedImage.TYPE_INT_ARGB);
        }

        int width = TARGET_SIZE;
        int height = TARGET_SIZE * frames.size();
        BufferedImage sheet = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        try {
            for (int i = 0; i < frames.size(); i++) {
                g.drawImage(frames.get(i).image(), 0, i * TARGET_SIZE, null);
            }
        } finally {
            g.dispose();
        }

        normalizeFrameAdvances(sheet, frames.size());

        return sheet;
    }

    /**
     * Normalizes the rightmost non-transparent pixel boundary across all frames of an animated
     * sprite sheet. Sets an imperceptible anchor pixel (alpha = 1) at the maximum rightmost column
     * on frames that do not reach it, ensuring Minecraft's BitmapFont$Loader calculates identical
     * advance values for every frame and eliminates horizontal text jitter.
     *
     * @return true if any modifications were made to the image
     */
    public static boolean normalizeFrameAdvances(BufferedImage sheet, int frameCount) {
        if (sheet == null || frameCount <= 1 || sheet.getWidth() != TARGET_SIZE || sheet.getHeight() != TARGET_SIZE * frameCount) {
            return false;
        }

        int maxRightX = -1;
        for (int f = 0; f < frameCount; f++) {
            int yOffset = f * TARGET_SIZE;
            for (int x = TARGET_SIZE - 1; x > maxRightX; x--) {
                for (int y = 0; y < TARGET_SIZE; y++) {
                    int alpha = (sheet.getRGB(x, yOffset + y) >> 24) & 0xFF;
                    if (alpha > 0) {
                        maxRightX = x;
                        break;
                    }
                }
            }
        }

        if (maxRightX < 0) {
            return false;
        }

        boolean modified = false;
        for (int f = 0; f < frameCount; f++) {
            int yOffset = f * TARGET_SIZE;
            boolean hasPixelAtMax = false;
            for (int y = 0; y < TARGET_SIZE; y++) {
                int alpha = (sheet.getRGB(maxRightX, yOffset + y) >> 24) & 0xFF;
                if (alpha > 0) {
                    hasPixelAtMax = true;
                    break;
                }
            }
            if (!hasPixelAtMax) {
                // Set an anchor pixel with alpha=1 (1/255, imperceptible to human eye)
                // Minecraft's NativeImage.getOpacity() checks opacity != 0, so 1 is treated as non-transparent.
                sheet.setRGB(maxRightX, yOffset, 0x01000000);
                modified = true;
            }
        }

        return modified;
    }

    static List<AnimationFrame> capFrames(List<AnimationFrame> frames, int max) {
        if (frames == null || frames.isEmpty() || max <= 0) {
            return List.of();
        }
        if (frames.size() <= max) {
            return frames;
        }

        int totalFrames = frames.size();
        List<AnimationFrame> sampled = new ArrayList<>(max);
        for (int i = 0; i < max; i++) {
            int start = (int) ((long) i * totalFrames / max);
            int end = (int) ((long) (i + 1) * totalFrames / max);
            int bucketDelay = 0;
            for (int j = start; j < end; j++) {
                bucketDelay += Math.max(10, frames.get(j).delayMs());
            }
            sampled.add(new AnimationFrame(frames.get(start).image(), bucketDelay));
        }
        return sampled;
    }

    public static BufferedImage scaleToTarget(BufferedImage src, int targetSize) {
        if (src == null) {
            return null;
        }
        targetSize = Math.max(1, targetSize);
        if (src.getWidth() == targetSize && src.getHeight() == targetSize) {
            return src;
        }

        BufferedImage scaled = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Center proportionally if not square
            int w = Math.max(1, src.getWidth());
            int h = Math.max(1, src.getHeight());
            double scale = Math.min((double) targetSize / w, (double) targetSize / h);
            int newW = Math.max(1, (int) Math.round(w * scale));
            int newH = Math.max(1, (int) Math.round(h * scale));
            int x = (targetSize - newW) / 2;
            int y = (targetSize - newH) / 2;

            g.drawImage(src, x, y, newW, newH, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }
}
