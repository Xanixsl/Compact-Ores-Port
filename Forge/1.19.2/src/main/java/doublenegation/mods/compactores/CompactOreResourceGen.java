package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.locating.IModFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Generates JSON resource files (blockstates, models, loot tables, tags)
 * AND texture PNGs on disk as a "generated" resource pack.
 *
 * Source textures are loaded from Forge's mod file system via
 * {@code ModList → IModFile.findResource()}, which works reliably
 * with Forge's SecureJar / union filesystem for both Minecraft and mod assets.
 *
 * The resource pack is placed at: config/compactores/resourcepack/
 */
public class CompactOreResourceGen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * Generate all resource JSONs and texture PNGs for the given ores.
     */
    public static Path generateResourcePack(List<CompactOre> ores) {
        Path rpRoot = FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("resourcepack");

        try {
            // pack.mcmeta
            Path packMcmeta = rpRoot.resolve("pack.mcmeta");
            writeJson(packMcmeta, Map.of(
                    "pack", Map.of(
                            "description", "Compact Ores Port generated resources",
                            "pack_format", 15
                    )
            ));

            for (CompactOre ore : ores) {
                String name = ore.getResourceName();
                String modId = CompactOres.MOD_ID;

                // ── Assets ──
                Path bsPath = rpRoot.resolve("assets").resolve(modId).resolve("blockstates").resolve(name + ".json");
                writeJson(bsPath, makeBlockstate(modId, name));

                Path bmPath = rpRoot.resolve("assets").resolve(modId).resolve("models/block").resolve(name + ".json");
                writeJson(bmPath, makeBlockModel(modId, name));

                Path imPath = rpRoot.resolve("assets").resolve(modId).resolve("models/item").resolve(name + ".json");
                writeJson(imPath, makeItemModel(modId, name));

                // ── Data ──
                Path ltPath = rpRoot.resolve("data").resolve(modId).resolve("loot_tables/blocks").resolve(name + ".json");
                writeJson(ltPath, makeLootTable());
            }

            // Generate texture PNGs
            generateTextures(rpRoot, ores);

            // Tag: mineable/pickaxe
            generatePickaxeTag(rpRoot, ores);

            LOGGER.info("Compact Ores Port: Generated resource pack at {}", rpRoot);
            return rpRoot;

        } catch (IOException e) {
            LOGGER.error("Failed to generate resource pack", e);
            return rpRoot;
        }
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  TEXTURE GENERATION
     * ══════════════════════════════════════════════════════════════════════ */

    private static void generateTextures(Path rpRoot, List<CompactOre> ores) {
        Path textureDir = rpRoot.resolve("assets")
                .resolve(CompactOres.MOD_ID)
                .resolve("textures").resolve("block");
        try {
            Files.createDirectories(textureDir);
        } catch (IOException e) {
            LOGGER.error("Failed to create texture directory", e);
            return;
        }

        int generated = 0;
        int fallbacks = 0;
        for (CompactOre ore : ores) {
            if (!ore.isGenerateTexture()) continue;

            Path texturePath = textureDir.resolve(ore.getResourceName() + ".png");

            try {
                BufferedImage oreImg = ore.getOreTexture() != null ? loadTexture(ore.getOreTexture()) : null;
                BufferedImage rockImg = ore.getRockTexture() != null ? loadTexture(ore.getRockTexture()) : null;

                if (oreImg != null && rockImg != null) {
                    BufferedImage result = generateCompactTexture(oreImg, rockImg,
                            ore.getMaxOreLayerColorDiff());

                    // Check if the algorithm produced meaningful ore layer pixels.
                    // If the result equals the ore texture (no ore layer detected),
                    // fall back to the shimmer effect for visual distinctiveness.
                    if (isTextureEffectivelyUnchanged(oreImg, result)) {
                        LOGGER.info("Ore layer detection produced no visible change for {} — using fallback shimmer",
                                ore.getResourceName());
                        result = generateFallbackTexture(oreImg);
                        fallbacks++;
                    }

                    ImageIO.write(result, "PNG", texturePath.toFile());
                    generated++;
                } else if (oreImg != null) {
                    // Rock texture missing or failed to load — use fallback shimmer
                    LOGGER.info("Rock texture unavailable for {} — using fallback shimmer texture",
                            ore.getResourceName());
                    BufferedImage result = generateFallbackTexture(oreImg);
                    ImageIO.write(result, "PNG", texturePath.toFile());
                    generated++;
                    fallbacks++;
                } else {
                    // Both oreImg and (probably) rockImg are null —
                    // generate a simple colored placeholder so the block is NOT invisible
                    LOGGER.warn("Could not load source textures for {}: ore={} ({}), rock={} ({}) — generating colored placeholder",
                            ore.getResourceName(),
                            ore.getOreTexture(), oreImg != null ? "OK" : "MISSING",
                            ore.getRockTexture(), rockImg != null ? "OK" : "MISSING");
                    BufferedImage result = generateColoredPlaceholder(ore.getResourceName());
                    ImageIO.write(result, "PNG", texturePath.toFile());
                    generated++;
                    fallbacks++;
                }
            } catch (Exception e) {
                LOGGER.error("Failed to generate texture for {}", ore.getResourceName(), e);
            }
        }
        LOGGER.info("Compact Ores Port: Generated {} texture PNGs ({} fallback shimmer) out of {} ores",
                generated, fallbacks, ores.size());
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  TEXTURE LOADING — four layered strategies
     * ══════════════════════════════════════════════════════════════════════ */

    /**
     * Load a texture PNG using multiple strategies in order:
     *   1. Forge ModList → IModFile.findResource()  (most reliable)
     *   2. ClassLoader.getResource() → URL.openStream()
     *   3. ClassLoader.getResourceAsStream()
     *   4. Thread context classloader
     *
     * If the exact path fails, tries common suffixes (_side, _top, _front)
     * for blocks that use multi-face textures (e.g. ancient_debris).
     *
     * @param textureLoc e.g. "minecraft:block/coal_ore"
     */
    private static BufferedImage loadTexture(String textureLoc) {
        // Try the exact path first
        BufferedImage img = loadTextureExact(textureLoc);
        if (img != null) return img;

        // Try common alternative suffixes for multi-face blocks
        String[] suffixes = {"_side", "_top", "_front"};
        for (String suffix : suffixes) {
            img = loadTextureExact(textureLoc + suffix);
            if (img != null) {
                LOGGER.info("Loaded texture via alternative path: {} → {}{}",
                        textureLoc, textureLoc, suffix);
                return img;
            }
        }

        // Try resolving from the block model JSON in the mod JAR
        img = resolveTextureFromModel(textureLoc);
        if (img != null) return img;

        LOGGER.warn("Texture not found by any strategy: {}", textureLoc);
        return null;
    }

    /**
     * Try to find the actual texture path by reading the block model JSON from the mod JAR.
     * Many mods use texture paths different from the block path, so this is the most reliable
     * fallback when the guessed path doesn't work.
     *
     * Flow: blockstates/{block}.json → model reference → models/block/{model}.json → texture path
     */
    private static BufferedImage resolveTextureFromModel(String textureLoc) {
        try {
            String[] parts = textureLoc.split(":", 2);
            if (parts.length < 2) return null;
            String namespace = parts[0];
            String texPath = parts[1];
            String blockPath = texPath.startsWith("block/") ? texPath.substring(6) : texPath;

            String bsJson = readStringFromModFile(namespace, "assets/" + namespace + "/blockstates/" + blockPath + ".json");
            if (bsJson == null) return null;

            // Extract ALL model references (handles multipart and variant blockstates)
            List<String> modelRefs = extractAllJsonValues(bsJson, "model");
            if (modelRefs.isEmpty()) return null;

            // Collect ALL texture values from all referenced models + parent chains
            List<String> allTextureRefs = new ArrayList<>();
            Set<String> visitedModels = new HashSet<>();
            for (String modelRef : modelRefs) {
                String modelNs = namespace;
                String modelPath = modelRef;
                if (modelRef.contains(":")) {
                    String[] mp = modelRef.split(":", 2);
                    modelNs = mp[0];
                    modelPath = mp[1];
                }
                collectTexturesFromModelChain(modelNs, modelPath, allTextureRefs, visitedModels);
            }

            // Known rock/base textures to deprioritize
            Set<String> rockTextures = Set.of(
                    "minecraft:block/stone", "minecraft:block/netherrack", "minecraft:block/deepslate",
                    "minecraft:block/end_stone", "minecraft:block/blackstone", "minecraft:block/tuff",
                    "minecraft:block/calcite", "minecraft:block/dripstone_block",
                    "minecraft:block/andesite", "minecraft:block/diorite", "minecraft:block/granite",
                    "minecraft:block/sandstone", "minecraft:block/red_sandstone",
                    "minecraft:block/basalt_side", "minecraft:block/basalt_top",
                    "minecraft:block/smooth_basalt", "minecraft:block/mud"
            );

            // Priority 1: textures from the ore mod's own namespace
            for (String textureRef : allTextureRefs) {
                String resolved = textureRef.contains(":") ? textureRef : namespace + ":" + textureRef;
                if (resolved.equals(textureLoc)) continue;
                if (resolved.startsWith(namespace + ":")) {
                    BufferedImage img = loadTextureExact(resolved);
                    if (img != null) {
                        LOGGER.info("Resolved texture from model: {}  {}", textureLoc, resolved);
                        return img;
                    }
                }
            }

            // Priority 2: any non-rock texture
            for (String textureRef : allTextureRefs) {
                String resolved = textureRef.contains(":") ? textureRef : namespace + ":" + textureRef;
                if (resolved.equals(textureLoc)) continue;
                if (rockTextures.contains(resolved)) continue;
                BufferedImage img = loadTextureExact(resolved);
                if (img != null) {
                    LOGGER.info("Resolved texture from model: {}  {}", textureLoc, resolved);
                    return img;
                }
            }

            // Priority 3: any loadable texture (fallback, may be rock)
            for (String textureRef : allTextureRefs) {
                String resolved = textureRef.contains(":") ? textureRef : namespace + ":" + textureRef;
                if (resolved.equals(textureLoc)) continue;
                BufferedImage img = loadTextureExact(resolved);
                if (img != null) {
                    LOGGER.info("Resolved texture from model: {}  {}", textureLoc, resolved);
                    return img;
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Model-based texture resolution failed for {}: {}", textureLoc, e.getMessage());
        }
        return null;
    }

    /**
     * Follow the model parent chain and collect all texture references.
     */
    private static void collectTexturesFromModelChain(String namespace, String modelPath,
                                                       List<String> textureRefs, Set<String> visited) {
        String fullPath = "assets/" + namespace + "/models/" + modelPath + ".json";
        if (!visited.add(fullPath)) return;

        String modelJson = readStringFromModFile(namespace, fullPath);
        if (modelJson == null) return;

        // Extract all texture values from this model's "textures" block
        extractAllTextureValues(modelJson, textureRefs);

        // Follow parent model chain
        String parent = extractJsonValue(modelJson, "parent");
        if (parent != null) {
            String parentNs = namespace;
            String parentPath = parent;
            if (parent.contains(":")) {
                String[] pp = parent.split(":", 2);
                parentNs = pp[0];
                parentPath = pp[1];
            }
            collectTexturesFromModelChain(parentNs, parentPath, textureRefs, visited);
        }
    }

    /**
     * Extract ALL "model" values from JSON (handles multipart + multiple variants).
     */
    private static List<String> extractAllJsonValues(String json, String key) {
        List<String> values = new ArrayList<>();
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\"" + java.util.regex.Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher matcher = pattern.matcher(json);
        while (matcher.find()) {
            String val = matcher.group(1);
            if (!values.contains(val)) values.add(val);
        }
        return values;
    }

    /**
     * Extract ALL texture values from a model JSON's "textures" block.
     * Skips "#reference" values (internal model references like "#particle").
     */
    private static void extractAllTextureValues(String modelJson, List<String> values) {
        int outerIdx = modelJson.indexOf("\"textures\"");
        if (outerIdx < 0) return;
        int braceStart = modelJson.indexOf('{', outerIdx);
        if (braceStart < 0) return;
        int depth = 0;
        int braceEnd = -1;
        for (int i = braceStart; i < modelJson.length(); i++) {
            if (modelJson.charAt(i) == '{') depth++;
            else if (modelJson.charAt(i) == '}') {
                depth--;
                if (depth == 0) { braceEnd = i; break; }
            }
        }
        if (braceEnd < 0) return;
        String texturesBlock = modelJson.substring(braceStart, braceEnd + 1);
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\"[^\"]+\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher matcher = pattern.matcher(texturesBlock);
        while (matcher.find()) {
            String val = matcher.group(1);
            if (!val.startsWith("#") && !values.contains(val)) {
                values.add(val);
            }
        }
    }

    /**
     * Read a text file from mod JAR using Forge's ModList.
     */
    private static String readStringFromModFile(String namespace, String fullPath) {
        try {
            String[] pathParts = fullPath.split("/");
            for (var modFileInfo : ModList.get().getModFiles()) {
                var modFile = modFileInfo.getFile();
                java.nio.file.Path resource = modFile.findResource(pathParts);
                if (resource != null && Files.exists(resource)) {
                    return Files.readString(resource);
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Failed to read {} from mod files: {}", fullPath, e.getMessage());
        }
        return null;
    }

    /** Simple regex extraction of "key": "value" from JSON string. */
    private static String extractJsonValue(String json, String key) {
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher matcher = pattern.matcher(json);
        if (matcher.find()) return matcher.group(1);
        return null;
    }

    /** Try to load a texture from the exact given path using all strategies. */
    private static BufferedImage loadTextureExact(String textureLoc) {
        String[] parts = textureLoc.split(":", 2);
        String namespace = parts.length > 1 ? parts[0] : "minecraft";
        String path      = parts.length > 1 ? parts[1] : parts[0];

        // Path components for IModFile.findResource()
        String[] pathParts = ("assets/" + namespace + "/textures/" + path + ".png").split("/");

        // Strategy 1: Forge ModList — scan ALL mod files for the resource
        try {
            BufferedImage img = loadFromModFiles(pathParts);
            if (img != null) return img;
        } catch (Exception e) {
            LOGGER.debug("ModList strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 2: ClassLoader.getResource() → URL.openStream()
        String entryPath = String.join("/", pathParts);
        try {
            var url = CompactOreResourceGen.class.getClassLoader().getResource(entryPath);
            if (url != null) {
                try (InputStream is = url.openStream()) {
                    BufferedImage img = ImageIO.read(is);
                    if (img != null) {
                        LOGGER.debug("Loaded texture via classloader URL: {}", textureLoc);
                        return img;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("ClassLoader URL strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 3: ClassLoader.getResourceAsStream() (no leading /)
        try (InputStream is = CompactOreResourceGen.class.getClassLoader()
                .getResourceAsStream(entryPath)) {
            if (is != null) {
                BufferedImage img = ImageIO.read(is);
                if (img != null) {
                    LOGGER.debug("Loaded texture via classloader stream: {}", textureLoc);
                    return img;
                }
            }
        } catch (Exception e) {
            LOGGER.debug("ClassLoader stream strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 4: Thread context classloader (different in some Forge setups)
        try {
            ClassLoader tcl = Thread.currentThread().getContextClassLoader();
            if (tcl != null) {
                try (InputStream is = tcl.getResourceAsStream(entryPath)) {
                    if (is != null) {
                        BufferedImage img = ImageIO.read(is);
                        if (img != null) {
                            LOGGER.debug("Loaded texture via context classloader: {}", textureLoc);
                            return img;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Context classloader strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        LOGGER.warn("Texture not found by any strategy: {}", textureLoc);
        return null;
    }

    /**
     * Search ALL mod files registered in Forge's ModList for a resource.
     * This is the most reliable approach because Forge's IModFile uses the
     * SecureJar union filesystem that includes both Minecraft and all mods.
     */
    private static BufferedImage loadFromModFiles(String[] pathParts) {
        try {
            for (var modFileInfo : ModList.get().getModFiles()) {
                IModFile modFile = modFileInfo.getFile();
                Path resource = modFile.findResource(pathParts);
                if (resource != null && Files.exists(resource)) {
                    try (InputStream is = Files.newInputStream(resource)) {
                        BufferedImage img = ImageIO.read(is);
                        if (img != null) {
                            LOGGER.debug("Loaded texture from mod file [{}]: {}",
                                    modFileInfo.moduleName(), String.join("/", pathParts));
                            return img;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Error scanning mod files: {}", e.getMessage());
        }
        return null;
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  TEXTURE COMPOSITING
     *  Faithfully reproduces the original Compact Ores algorithm:
     *    1. Detect ore layer pixels (different from rock) → separate into
     *       "definite ore" (far from rock average) and "borderline ore"
     *    2. Draw original ore texture as base
     *    3. Overlay borderline ore at 4 offsets with 50% alpha
     *    4. Overlay definite ore at same 4 offsets with FULL opacity
     *    Offsets: (0,0), (+1,+1), (-1,-1), (+1,0)
     * ══════════════════════════════════════════════════════════════════════ */

    /**
     * Generate the compact ore texture matching the original mod's algorithm.
     */
    private static BufferedImage generateCompactTexture(BufferedImage oreImg, BufferedImage rockImg,
                                                        int maxColorDiff) {
        int width = oreImg.getWidth();
        int height = Math.min(oreImg.getHeight(), width); // first frame for animated textures

        // Detect ore layer → two images (borderline at 50%, definite at 100%)
        BufferedImage borderlineLayer; // drawn at 50% alpha
        BufferedImage definiteLayer;   // drawn at full opacity

        if (maxColorDiff < -2) {
            // Shading-Aware detector (default mode, maxColorDiff == -3)
            var pair = findOreLayerShadingAware(oreImg, rockImg, width, height);
            borderlineLayer = pair[0];
            definiteLayer = pair[1];
        } else if (maxColorDiff == -2) {
            // Auto RGB — simple ore detection
            definiteLayer = findOreLayerSimple(oreImg, rockImg, width, height, 30);
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        } else if (maxColorDiff == -1) {
            // Exact match
            definiteLayer = findOreLayerExactMatch(oreImg, rockImg, width, height);
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        } else {
            // Threshold-based
            definiteLayer = findOreLayerSimple(oreImg, rockImg, width, height, Math.max(maxColorDiff, 1));
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        }

        // Compute offsets (original: max(1, size/16))
        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);

        // Build result using Graphics2D compositing (exactly like the original)
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();

        // Step 1: Draw original ore texture as base
        g.drawImage(oreImg.getSubimage(0, 0, width, height), 0, 0, null);

        // Step 2: Overlay borderline layer at 50% alpha in 4 positions
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.drawImage(borderlineLayer, 0, 0, null);
        g.drawImage(borderlineLayer, offX, offY, null);
        g.drawImage(borderlineLayer, -offX, -offY, null);
        g.drawImage(borderlineLayer, offX, 0, null);
        g.setComposite(saved);

        // Step 3: Overlay definite layer at full opacity in 4 positions
        g.drawImage(definiteLayer, 0, 0, null);
        g.drawImage(definiteLayer, offX, offY, null);
        g.drawImage(definiteLayer, -offX, -offY, null);
        g.drawImage(definiteLayer, offX, 0, null);

        g.dispose();
        return result;
    }

    /**
     * Shading-Aware ore layer detection (maxColorDiff < -2, the default).
     * Returns [borderlineLayer, definiteLayer].
     *
     * Algorithm:
     * 1. Compute min/max/avg RGB of rock texture
     * 2. For each ore pixel outside rock's RGB range, accumulate as ore
     * 3. Compute avg ore RGB
     * 4. Separation distance = euclidean distance between rock avg and ore avg
     * 5. For each ore pixel:
     *    - If distance to rock avg > separation → definite ore
     *    - Else if outside rock min/max range → borderline ore
     */
    private static BufferedImage[] findOreLayerShadingAware(BufferedImage oreImg, BufferedImage rockImg,
                                                             int width, int height) {
        // Pass 1: compute rock texture min/max/avg RGB
        int minR = 255, maxR = 0, minG = 255, maxG = 0, minB = 255, maxB = 0;
        long sumR = 0, sumG = 0, sumB = 0;
        int count = 0;

        for (int y = 0; y < Math.min(rockImg.getHeight(), rockImg.getWidth()); y++) {
            for (int x = 0; x < rockImg.getWidth(); x++) {
                int pixel = rockImg.getRGB(x, y);
                if ((pixel & 0xFF000000) == 0) continue; // skip transparent
                int r = (pixel >> 16) & 0xFF, g = (pixel >> 8) & 0xFF, b = pixel & 0xFF;
                minR = Math.min(minR, r); maxR = Math.max(maxR, r);
                minG = Math.min(minG, g); maxG = Math.max(maxG, g);
                minB = Math.min(minB, b); maxB = Math.max(maxB, b);
                sumR += r; sumG += g; sumB += b;
                count++;
            }
        }
        if (count == 0) count = 1;
        int avgRockR = (int)(sumR / count), avgRockG = (int)(sumG / count), avgRockB = (int)(sumB / count);

        // Pass 2: compute avg ore RGB (pixels outside rock range in the ore texture)
        long oreSumR = 0, oreSumG = 0, oreSumB = 0;
        int oreCount = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                if ((pixel & 0xFF000000) == 0) continue;
                int r = (pixel >> 16) & 0xFF, g = (pixel >> 8) & 0xFF, b = pixel & 0xFF;
                if (r < minR || r > maxR || g < minG || g > maxG || b < minB || b > maxB) {
                    oreSumR += r; oreSumG += g; oreSumB += b;
                    oreCount++;
                }
            }
        }
        if (oreCount == 0) oreCount = 1;
        int avgOreR = (int)(oreSumR / oreCount), avgOreG = (int)(oreSumG / oreCount), avgOreB = (int)(oreSumB / oreCount);

        // Separation distance = euclidean distance between rock avg and ore avg
        double separation = Math.sqrt(
                (double)(avgRockR - avgOreR) * (avgRockR - avgOreR) +
                (double)(avgRockG - avgOreG) * (avgRockG - avgOreG) +
                (double)(avgRockB - avgOreB) * (avgRockB - avgOreB)
        );

        // Pass 3: classify each ore pixel
        BufferedImage borderline = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        BufferedImage definite = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                if ((pixel & 0xFF000000) == 0) continue;
                int r = (pixel >> 16) & 0xFF, g = (pixel >> 8) & 0xFF, b = pixel & 0xFF;

                double distFromRock = Math.sqrt(
                        (double)(avgRockR - r) * (avgRockR - r) +
                        (double)(avgRockG - g) * (avgRockG - g) +
                        (double)(avgRockB - b) * (avgRockB - b)
                );

                if (distFromRock > separation) {
                    // Definite ore pixel — far from rock average
                    definite.setRGB(x, y, pixel);
                } else if (r < minR || r > maxR || g < minG || g > maxG || b < minB || b > maxB) {
                    // Borderline ore pixel — outside rock range but close in distance
                    borderline.setRGB(x, y, pixel);
                }
            }
        }

        return new BufferedImage[]{borderline, definite};
    }

    /**
     * Exact-match ore detector: any pixel != rock → ore layer.
     */
    private static BufferedImage findOreLayerExactMatch(BufferedImage oreImg, BufferedImage rockImg,
                                                         int width, int height) {
        BufferedImage layer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rockX = x % rockImg.getWidth();
                int rockY = y % Math.min(rockImg.getHeight(), rockImg.getWidth());
                if (oreImg.getRGB(x, y) != rockImg.getRGB(rockX, rockY)) {
                    layer.setRGB(x, y, oreImg.getRGB(x, y));
                }
            }
        }
        return layer;
    }

    /**
     * Simple RGB-difference detector: ore pixel if rgbDifference > threshold.
     */
    private static BufferedImage findOreLayerSimple(BufferedImage oreImg, BufferedImage rockImg,
                                                     int width, int height, int threshold) {
        BufferedImage layer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rockX = x % rockImg.getWidth();
                int rockY = y % Math.min(rockImg.getHeight(), rockImg.getWidth());
                if (rgbDifference(oreImg.getRGB(x, y), rockImg.getRGB(rockX, rockY)) > threshold) {
                    layer.setRGB(x, y, oreImg.getRGB(x, y));
                }
            }
        }
        return layer;
    }

    private static int rgbDifference(int c1, int c2) {
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        return Math.abs(r1 - r2) + Math.abs(g1 - g2) + Math.abs(b1 - b2);
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  FALLBACK TEXTURE — "Compact Shimmer" for blocks where normal
     *  ore-layer detection fails (ancient debris, monolithic blocks, etc.)
     *
     *  Instead of showing a missing texture (black-purple),
     *  we overlay a diagonal cross-hatch pattern with a golden tint
     *  on top of the original ore texture. The result is visually distinct
     *  yet clearly recognizable as the original block.
     * ══════════════════════════════════════════════════════════════════════ */

    /**
     * Check whether the compact texture is effectively the same as the input.
     * This happens when the ore-detection algorithm found zero ore-layer pixels
     * (e.g. for monolithic blocks like ancient_debris).
     */
    private static boolean isTextureEffectivelyUnchanged(BufferedImage original, BufferedImage result) {
        int w = original.getWidth();
        int h = Math.min(original.getHeight(), w);
        int diffPixels = 0;
        int totalPixels = w * h;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (original.getRGB(x, y) != result.getRGB(x, y)) {
                    diffPixels++;
                }
            }
        }
        // If fewer than 2% of pixels changed, consider it unchanged
        return diffPixels < totalPixels * 0.02;
    }

    /**
     * Generate a fallback "compact" texture when ore-layer detection fails.
     * Uses a combination of saturation boost + self-overlay at offset to create
     * a visually denser/richer version of the ore texture.
     * The result looks like a concentrated version of the original ore.
     */
    private static BufferedImage generateFallbackTexture(BufferedImage oreImg) {
        int width = oreImg.getWidth();
        int height = Math.min(oreImg.getHeight(), width);

        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        // Step 1: Copy original with saturation boost
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                int a = (pixel >> 24) & 0xFF;
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;

                float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
                hsb[1] = Math.min(1.0f, hsb[1] * 1.30f); // +30% saturation
                hsb[2] = Math.min(1.0f, hsb[2] * 1.05f); // +5% brightness
                int rgb = java.awt.Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]);
                result.setRGB(x, y, (a << 24) | (rgb & 0x00FFFFFF));
            }
        }

        // Step 2: Overlay the most saturated pixels at a 1-pixel offset
        // This creates a "denser" look without grid lines or quadrants
        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;

                float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
                // Only overlay pixels with significant saturation (actual ore pixels)
                if (hsb[1] > 0.15f) {
                    int destX = (x + offX) % width;
                    int destY = (y + offY) % height;
                    // Blend at 40% opacity
                    int existing = result.getRGB(destX, destY);
                    int er = (existing >> 16) & 0xFF;
                    int eg = (existing >> 8) & 0xFF;
                    int eb = existing & 0xFF;
                    int br2 = (int)(er * 0.6f + r * 0.4f);
                    int bg2 = (int)(eg * 0.6f + g * 0.4f);
                    int bb2 = (int)(eb * 0.6f + b * 0.4f);
                    result.setRGB(destX, destY, (0xFF << 24) | (br2 << 16) | (bg2 << 8) | bb2);
                }
            }
        }

        return result;
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  COLORED PLACEHOLDER — last-resort when no source texture loaded
     * ══════════════════════════════════════════════════════════════════════ */

    /**
     * Generate a deterministic 16×16 colored placeholder texture.
     * Creates a realistic stone base with clustered ore veins,
     * matching the visual style of vanilla Minecraft ores.
     */
    private static BufferedImage generateColoredPlaceholder(String resourceName) {
        int w = 16, h = 16;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        // Derive a deterministic ore colour from the resource name
        int hash = resourceName.hashCode();
        float hue = (hash & 0xFFFF) / 65535f;
        float saturation = 0.55f + ((hash >> 16) & 0xFF) / 510f; // 0.55–1.0
        float brightness = 0.6f + ((hash >> 24) & 0x7F) / 508f;  // 0.6–0.85
        int oreRgb = java.awt.Color.HSBtoRGB(hue, saturation, brightness);
        int oreR = (oreRgb >> 16) & 0xFF;
        int oreG = (oreRgb >> 8) & 0xFF;
        int oreB = oreRgb & 0xFF;

        // Realistic stone base with natural noise (matches Minecraft stone tones)
        Random rng = new Random(hash);
        int[][] stoneBase = new int[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int noise = rng.nextInt(16) - 8;
                int base = 125 + noise;
                // Add subtle horizontal banding like real stone
                if ((y + (hash >> 4)) % 4 == 0) base -= 4;
                base = clamp(base);
                stoneBase[y][x] = base;
                img.setRGB(x, y, (0xFF << 24) | (base << 16) | (base << 8) | base);
            }
        }

        // Generate 3-4 organic ore clusters (not random specks)
        // Each cluster is a connected blob of 3-6 pixels
        int clusterCount = 3 + rng.nextInt(2);
        for (int c = 0; c < clusterCount; c++) {
            int cx = 2 + rng.nextInt(w - 4);
            int cy = 2 + rng.nextInt(h - 4);
            int clusterSize = 3 + rng.nextInt(4);

            for (int p = 0; p < clusterSize; p++) {
                int px = cx + rng.nextInt(3) - 1;
                int py = cy + rng.nextInt(3) - 1;
                if (px < 0 || px >= w || py < 0 || py >= h) continue;

                int n = rng.nextInt(20) - 10;
                int pr = clamp(oreR + n);
                int pg = clamp(oreG + n);
                int pb = clamp(oreB + n);
                img.setRGB(px, py, (0xFF << 24) | (pr << 16) | (pg << 8) | pb);

                // Add a subtle highlight pixel next to cluster for depth
                if (p == 0 && px + 1 < w) {
                    int hr = clamp(oreR + 25);
                    int hg = clamp(oreG + 25);
                    int hb = clamp(oreB + 25);
                    img.setRGB(px + 1, py, (0xFF << 24) | (hr << 16) | (hg << 8) | hb);
                }
                // Add a shadow pixel below for depth
                if (p == 1 && py + 1 < h) {
                    int sr = clamp(oreR - 20);
                    int sg = clamp(oreG - 20);
                    int sb = clamp(oreB - 20);
                    img.setRGB(px, py + 1, (0xFF << 24) | (sr << 16) | (sg << 8) | sb);
                }
            }
        }

        LOGGER.info("Generated colored placeholder texture for {}", resourceName);
        return img;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    /* ══════════════════════════════════════════════════════════════════════
     *  JSON HELPERS
     * ══════════════════════════════════════════════════════════════════════ */

    private static Map<String, Object> makeBlockstate(String modId, String name) {
        return Map.of("variants", Map.of("", Map.of("model", modId + ":block/" + name)));
    }

    private static Map<String, Object> makeBlockModel(String modId, String name) {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("parent", "minecraft:block/cube_all");
        model.put("textures", Map.of("all", modId + ":block/" + name));
        return model;
    }

    private static Map<String, Object> makeItemModel(String modId, String name) {
        return Map.of("parent", modId + ":block/" + name);
    }

    private static Map<String, Object> makeLootTable() {
        Map<String, Object> lt = new LinkedHashMap<>();
        lt.put("type", "minecraft:block");
        lt.put("pools", new ArrayList<>());
        return lt;
    }

    private static void generatePickaxeTag(Path rpRoot, List<CompactOre> ores) throws IOException {
        List<String> values = new ArrayList<>();
        for (CompactOre ore : ores) {
            values.add(CompactOres.MOD_ID + ":" + ore.getResourceName());
        }
        Map<String, Object> tag = new LinkedHashMap<>();
        tag.put("replace", false);
        tag.put("values", values);
        writeJson(rpRoot.resolve("data/minecraft/tags/blocks/mineable/pickaxe.json"), tag);
    }

    private static void writeJson(Path path, Object data) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(data));
    }
}
