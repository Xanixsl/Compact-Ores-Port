package doublenegation.mods.compactores;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Generates compact ore textures at runtime by combining the ore layer
 * with a duplicated overlay pattern. Client-side only.
 */
public class CompactOreTexture {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Map<String, NativeImage> textureCache = new HashMap<>();

    /**
     * Generate a compact ore texture from the ore and rock textures.
     *
     * @param oreTextureLoc  e.g. "minecraft:block/coal_ore"
     * @param rockTextureLoc e.g. "minecraft:block/stone"
     * @param maxColorDiff   ore layer detection parameter
     * @return the generated NativeImage, or null on failure
     */
    public static NativeImage generate(String oreTextureLoc, String rockTextureLoc, int maxColorDiff) {
        String cacheKey = oreTextureLoc + "|" + rockTextureLoc + "|" + maxColorDiff;
        if (textureCache.containsKey(cacheKey)) {
            return textureCache.get(cacheKey);
        }

        try {
            ResourceManager resourceManager = Minecraft.getInstance().getResourceManager();

            NativeImage oreImage = loadTexture(resourceManager, parseTextureLocation(oreTextureLoc));
            NativeImage rockImage = loadTexture(resourceManager, parseTextureLocation(rockTextureLoc));

            if (oreImage == null || rockImage == null) {
                LOGGER.warn("Failed to load textures for compact ore: ore={}, rock={}", oreTextureLoc, rockTextureLoc);
                return null;
            }

            // Ensure same dimensions
            int width = oreImage.getWidth();
            int height = Math.min(oreImage.getHeight(), width); // Use first frame for animated textures

            // Find ore layer pixels (pixels that differ from rock)
            boolean[][] oreLayer = findOreLayer(oreImage, rockImage, width, height, maxColorDiff);

            // Generate compact texture: base ore + overlay with offsets
            NativeImage result = new NativeImage(width, height, false);

            // Copy base ore texture
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    result.setPixelRGBA(x, y, oreImage.getPixelRGBA(x, y));
                }
            }

            // Add ore layer overlay with offsets for "dense" appearance
            int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] offset : offsets) {
                for (int x = 0; x < width; x++) {
                    for (int y = 0; y < height; y++) {
                        int ox = (x + offset[0] + width) % width;
                        int oy = (y + offset[1] + height) % height;
                        if (oreLayer[ox][oy]) {
                            int oreColor = oreImage.getPixelRGBA(ox, oy);
                            int existingColor = result.getPixelRGBA(x, y);
                            result.setPixelRGBA(x, y, blendColors(existingColor, oreColor, 0.35f));
                        }
                    }
                }
            }

            textureCache.put(cacheKey, result);
            return result;

        } catch (Exception e) {
            LOGGER.error("Failed to generate compact ore texture", e);
            return null;
        }
    }

    /**
     * Find which pixels are "ore" (differ from rock texture).
     */
    private static boolean[][] findOreLayer(NativeImage ore, NativeImage rock,
                                            int width, int height, int maxColorDiff) {
        boolean[][] layer = new boolean[width][height];

        // Scale rock to ore size if needed
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int rockX = x % rock.getWidth();
                int rockY = y % Math.min(rock.getHeight(), rock.getWidth());

                int orePixel = ore.getPixelRGBA(x, y);
                int rockPixel = rock.getPixelRGBA(rockX, rockY);

                if (maxColorDiff == -1) {
                    // Exact match: ore pixel != rock pixel => it's ore
                    layer[x][y] = orePixel != rockPixel;
                } else if (maxColorDiff == -2 || maxColorDiff == -3) {
                    // RGB change intensity
                    layer[x][y] = rgbDifference(orePixel, rockPixel) > 30;
                } else {
                    // Sum of RGB differences
                    int threshold = Math.max(maxColorDiff, 1);
                    layer[x][y] = rgbDifference(orePixel, rockPixel) > threshold;
                }
            }
        }
        return layer;
    }

    private static int rgbDifference(int color1, int color2) {
        int r1 = (color1 >> 0) & 0xFF, g1 = (color1 >> 8) & 0xFF, b1 = (color1 >> 16) & 0xFF;
        int r2 = (color2 >> 0) & 0xFF, g2 = (color2 >> 8) & 0xFF, b2 = (color2 >> 16) & 0xFF;
        return Math.abs(r1 - r2) + Math.abs(g1 - g2) + Math.abs(b1 - b2);
    }

    private static int blendColors(int base, int overlay, float alpha) {
        int bR = (base >> 0) & 0xFF, bG = (base >> 8) & 0xFF, bB = (base >> 16) & 0xFF, bA = (base >> 24) & 0xFF;
        int oR = (overlay >> 0) & 0xFF, oG = (overlay >> 8) & 0xFF, oB = (overlay >> 16) & 0xFF;

        int rR = (int) (bR * (1 - alpha) + oR * alpha);
        int rG = (int) (bG * (1 - alpha) + oG * alpha);
        int rB = (int) (bB * (1 - alpha) + oB * alpha);

        return (bA << 24) | (rB << 16) | (rG << 8) | rR;
    }

    private static ResourceLocation parseTextureLocation(String loc) {
        // "minecraft:block/coal_ore" -> ResourceLocation("minecraft", "textures/block/coal_ore.png")
        String[] parts = loc.split(":", 2);
        String namespace = parts.length > 1 ? parts[0] : "minecraft";
        String path = parts.length > 1 ? parts[1] : parts[0];
        return ResourceLocation.fromNamespaceAndPath(namespace, "textures/" + path + ".png");
    }

    private static NativeImage loadTexture(ResourceManager manager, ResourceLocation loc) {
        try {
            Optional<Resource> res = manager.getResource(loc);
            if (res.isPresent()) {
                try (InputStream is = res.get().open()) {
                    return NativeImage.read(is);
                }
            }
        } catch (IOException e) {
            LOGGER.debug("Could not load texture: {}", loc);
        }
        return null;
    }

    public static void clearCache() {
        for (NativeImage img : textureCache.values()) {
            img.close();
        }
        textureCache.clear();
    }
}
