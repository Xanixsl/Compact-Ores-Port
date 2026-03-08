package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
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
 * Source textures are loaded from mod JARs via FabricLoader + classloader.
 * The resource pack is placed at: config/compactores/resourcepack/
 */
public class CompactOreResourceGen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Path generateResourcePack(List<CompactOre> ores) {
        Path rpRoot = FabricLoader.getInstance().getConfigDir().resolve("compactores").resolve("resourcepack");
        LOGGER.info("Generating resource pack at: {} ({} ores)", rpRoot, ores.size());
        LOGGER.info("Config dir: {}", FabricLoader.getInstance().getConfigDir());

        try {
            Path packMcmeta = rpRoot.resolve("pack.mcmeta");
            writeJson(packMcmeta, Map.of(
                    "pack", Map.of(
                            "description", "Compact Ores Port generated resources",
                            "pack_format", 9
                    )
            ));
            LOGGER.info("Written pack.mcmeta: {}", packMcmeta);

            // Collect active ore names for cleanup
            Set<String> activeNames = new HashSet<>();
            for (CompactOre ore : ores) {
                activeNames.add(ore.getResourceName());
            }

            // Clean up stale blockstate/model/texture/loot files for removed ores
            String modId = CompactOres.MOD_ID;
            cleanupStaleFiles(rpRoot.resolve("assets").resolve(modId).resolve("blockstates"), activeNames);
            cleanupStaleFiles(rpRoot.resolve("assets").resolve(modId).resolve("models/block"), activeNames);
            cleanupStaleFiles(rpRoot.resolve("assets").resolve(modId).resolve("models/item"), activeNames);
            cleanupStaleFiles(rpRoot.resolve("assets").resolve(modId).resolve("textures/block"), activeNames);
            cleanupStaleFiles(rpRoot.resolve("data").resolve(modId).resolve("loot_tables/blocks"), activeNames);

            for (CompactOre ore : ores) {
                String name = ore.getResourceName();

                Path bsPath = rpRoot.resolve("assets").resolve(modId).resolve("blockstates").resolve(name + ".json");
                writeJson(bsPath, makeBlockstate(modId, name));

                Path bmPath = rpRoot.resolve("assets").resolve(modId).resolve("models/block").resolve(name + ".json");
                writeJson(bmPath, makeBlockModel(modId, name));

                Path imPath = rpRoot.resolve("assets").resolve(modId).resolve("models/item").resolve(name + ".json");
                writeJson(imPath, makeItemModel(modId, name));

                Path ltPath = rpRoot.resolve("data").resolve(modId).resolve("loot_tables/blocks").resolve(name + ".json");
                writeJson(ltPath, makeLootTable());
            }
            LOGGER.info("Generated JSON files for {} ores", ores.size());

            generateTextures(rpRoot, ores);
            generatePickaxeTag(rpRoot, ores);

            // Diagnostic: verify pack structure
            LOGGER.info("Resource pack root exists: {}", Files.exists(rpRoot));
            LOGGER.info("pack.mcmeta exists: {}", Files.exists(rpRoot.resolve("pack.mcmeta")));
            Path assetsDir = rpRoot.resolve("assets").resolve(CompactOres.MOD_ID);
            if (Files.exists(assetsDir)) {
                try (var walk = Files.walk(assetsDir)) {
                    long fileCount = walk.filter(Files::isRegularFile).count();
                    LOGGER.info("Total asset files in resource pack: {}", fileCount);
                }
            }

            LOGGER.info("Compact Ores Port: Generated resource pack at {}", rpRoot);
            return rpRoot;

        } catch (IOException e) {
            LOGGER.error("Failed to generate resource pack at {}", rpRoot, e);
            return rpRoot;
        }
    }

    /**
     * Remove .json/.png files from a directory that don't match any active ore name.
     */
    private static void cleanupStaleFiles(Path dir, Set<String> activeNames) {
        if (!Files.exists(dir)) return;
        try (var stream = Files.list(dir)) {
            stream.forEach(file -> {
                String fileName = file.getFileName().toString();
                String nameWithoutExt = fileName.contains(".")
                        ? fileName.substring(0, fileName.lastIndexOf('.'))
                        : fileName;
                if (!activeNames.contains(nameWithoutExt)) {
                    try {
                        Files.deleteIfExists(file);
                        LOGGER.info("Cleaned up stale resource file: {}", fileName);
                    } catch (IOException e) {
                        LOGGER.warn("Failed to delete stale file: {}", file, e);
                    }
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Failed to list directory for cleanup: {}", dir, e);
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
            LOGGER.info("Texture directory: {}", textureDir);
        } catch (IOException e) {
            LOGGER.error("Failed to create texture directory: {}", textureDir, e);
            return;
        }

        int generated = 0;
        int fallbacks = 0;
        for (CompactOre ore : ores) {
            if (!ore.isGenerateTexture()) {
                LOGGER.debug("Skipping texture for {} (generateTexture=false)", ore.getResourceName());
                continue;
            }

            Path texturePath = textureDir.resolve(ore.getResourceName() + ".png");

            try {
                BufferedImage oreImg = ore.getOreTexture() != null ? loadTexture(ore.getOreTexture()) : null;
                BufferedImage rockImg = ore.getRockTexture() != null ? loadTexture(ore.getRockTexture()) : null;

                LOGGER.info("Texture gen for {}: ore={} ({}), rock={} ({})",
                        ore.getResourceName(),
                        ore.getOreTexture(), oreImg != null ? oreImg.getWidth() + "x" + oreImg.getHeight() : "null",
                        ore.getRockTexture(), rockImg != null ? rockImg.getWidth() + "x" + rockImg.getHeight() : "null");

                BufferedImage result;
                if (oreImg != null && rockImg != null) {
                    result = generateCompactTexture(oreImg, rockImg,
                            ore.getMaxOreLayerColorDiff());
                    if (isTextureEffectivelyUnchanged(oreImg, result)) {
                        LOGGER.info("Ore layer detection produced no visible change for {} — using fallback shimmer",
                                ore.getResourceName());
                        result = generateFallbackTexture(oreImg);
                        fallbacks++;
                    }
                } else if (oreImg != null) {
                    LOGGER.info("Rock texture unavailable for {} — using fallback shimmer texture",
                            ore.getResourceName());
                    result = generateFallbackTexture(oreImg);
                    fallbacks++;
                } else {
                    LOGGER.warn("Could not load source textures for {} — generating colored placeholder",
                            ore.getResourceName());
                    result = generateColoredPlaceholder(ore.getResourceName());
                    fallbacks++;
                }

                writePng(result, texturePath);
                generated++;

                if (Files.exists(texturePath)) {
                    LOGGER.debug("Written texture: {} ({} bytes)", texturePath.getFileName(), Files.size(texturePath));
                } else {
                    LOGGER.error("Texture file NOT found after writing: {}", texturePath);
                }
            } catch (Exception e) {
                LOGGER.error("Failed to generate texture for {}", ore.getResourceName(), e);
            }
        }
        LOGGER.info("Compact Ores Port: Generated {} texture PNGs ({} fallback shimmer) out of {} ores",
                generated, fallbacks, ores.size());

        // Diagnostic: list all generated files
        try (var stream = Files.list(textureDir)) {
            long count = stream.count();
            LOGGER.info("Texture directory contains {} files", count);
        } catch (IOException e) {
            LOGGER.warn("Could not list texture directory", e);
        }
    }

    /**
     * Write a BufferedImage as PNG. First tries ImageIO, falls back to manual PNG encoding.
     */
    private static void writePng(BufferedImage img, Path path) throws IOException {
        // Try ImageIO first
        try {
            boolean written = ImageIO.write(img, "PNG", path.toFile());
            if (written && Files.exists(path) && Files.size(path) > 0) {
                return; // success
            }
            LOGGER.warn("ImageIO.write returned {} for {} (exists={}, size={}), trying manual PNG",
                    written, path.getFileName(), Files.exists(path),
                    Files.exists(path) ? Files.size(path) : -1);
        } catch (Exception e) {
            LOGGER.warn("ImageIO.write threw exception for {}: {}, trying manual PNG",
                    path.getFileName(), e.getMessage());
        }

        // Manual PNG encoding fallback
        writeManualPng(img, path);
    }

    /**
     * Minimal PNG encoder that doesn't depend on ImageIO service providers.
     * Writes a valid RGBA PNG file using raw byte manipulation + zlib compression.
     */
    private static void writeManualPng(BufferedImage img, Path path) throws IOException {
        int w = img.getWidth();
        int h = img.getHeight();

        // Collect raw RGBA pixel data with filter bytes
        byte[] rawData = new byte[(w * 4 + 1) * h];
        int pos = 0;
        for (int y = 0; y < h; y++) {
            rawData[pos++] = 0; // filter: None
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                rawData[pos++] = (byte) ((argb >> 16) & 0xFF); // R
                rawData[pos++] = (byte) ((argb >> 8) & 0xFF);  // G
                rawData[pos++] = (byte) (argb & 0xFF);          // B
                rawData[pos++] = (byte) ((argb >> 24) & 0xFF); // A
            }
        }

        // Compress with zlib (Deflater default = zlib format, which PNG requires)
        java.util.zip.Deflater deflater = new java.util.zip.Deflater();
        deflater.setInput(rawData);
        deflater.finish();
        java.io.ByteArrayOutputStream compBuf = new java.io.ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        while (!deflater.finished()) {
            int n = deflater.deflate(tmp);
            compBuf.write(tmp, 0, n);
        }
        deflater.end();
        byte[] compressedData = compBuf.toByteArray();

        // Build IHDR data
        java.io.ByteArrayOutputStream ihdrBuf = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream ihdrDos = new java.io.DataOutputStream(ihdrBuf);
        ihdrDos.writeInt(w);    // width
        ihdrDos.writeInt(h);    // height
        ihdrDos.writeByte(8);   // bit depth
        ihdrDos.writeByte(6);   // color type: RGBA
        ihdrDos.writeByte(0);   // compression method
        ihdrDos.writeByte(0);   // filter method
        ihdrDos.writeByte(0);   // interlace method
        byte[] ihdrData = ihdrBuf.toByteArray();

        // Write PNG file
        try (java.io.DataOutputStream dos = new java.io.DataOutputStream(
                new java.io.BufferedOutputStream(Files.newOutputStream(path)))) {
            // PNG signature
            dos.write(new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
            // IHDR chunk
            writePngChunk(dos, new byte[]{73, 72, 68, 82}, ihdrData);
            // IDAT chunk
            writePngChunk(dos, new byte[]{73, 68, 65, 84}, compressedData);
            // IEND chunk
            writePngChunk(dos, new byte[]{73, 69, 78, 68}, new byte[0]);
        }
        LOGGER.info("Written PNG via manual encoder: {} ({} bytes)", path.getFileName(), Files.size(path));
    }

    private static void writePngChunk(java.io.DataOutputStream dos, byte[] type, byte[] data) throws IOException {
        dos.writeInt(data.length);
        dos.write(type);
        dos.write(data);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(type);
        crc.update(data);
        dos.writeInt((int) crc.getValue());
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  TEXTURE LOADING — Fabric: classloader + ModContainer.findPath()
     * ══════════════════════════════════════════════════════════════════════ */

    private static BufferedImage loadTexture(String textureLoc) {
        BufferedImage img = loadTextureExact(textureLoc);
        if (img != null) return img;

        String[] suffixes = {"_side", "_top", "_front"};
        for (String suffix : suffixes) {
            img = loadTextureExact(textureLoc + suffix);
            if (img != null) {
                LOGGER.info("Loaded texture via alternative path: {} → {}{}", textureLoc, textureLoc, suffix);
                return img;
            }
        }

        img = resolveTextureFromModel(textureLoc);
        if (img != null) return img;

        LOGGER.warn("Texture not found by any strategy: {}", textureLoc);
        return null;
    }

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
     * Read a text file from mod JARs using FabricLoader mod containers + classloader.
     */
    private static String readStringFromModFile(String namespace, String fullPath) {
        // Strategy 1: classloader
        try {
            try (InputStream is = CompactOreResourceGen.class.getClassLoader().getResourceAsStream(fullPath)) {
                if (is != null) return new String(is.readAllBytes());
            }
        } catch (Exception e) {
            LOGGER.debug("Classloader failed for {}: {}", fullPath, e.getMessage());
        }

        // Strategy 2: FabricLoader mod containers
        try {
            for (var modContainer : FabricLoader.getInstance().getAllMods()) {
                Optional<Path> path = modContainer.findPath(fullPath);
                if (path.isPresent() && Files.exists(path.get())) {
                    return Files.readString(path.get());
                }
            }
        } catch (Exception e) {
            LOGGER.debug("ModContainer failed for {}: {}", fullPath, e.getMessage());
        }
        return null;
    }

    private static String extractJsonValue(String json, String key) {
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"");
        java.util.regex.Matcher matcher = pattern.matcher(json);
        if (matcher.find()) return matcher.group(1);
        return null;
    }

    private static BufferedImage loadTextureExact(String textureLoc) {
        String[] parts = textureLoc.split(":", 2);
        String namespace = parts.length > 1 ? parts[0] : "minecraft";
        String path      = parts.length > 1 ? parts[1] : parts[0];
        String entryPath = "assets/" + namespace + "/textures/" + path + ".png";

        // Strategy 1: FabricLoader mod containers
        try {
            for (var modContainer : FabricLoader.getInstance().getAllMods()) {
                Optional<Path> resourcePath = modContainer.findPath(entryPath);
                if (resourcePath.isPresent() && Files.exists(resourcePath.get())) {
                    try (InputStream is = Files.newInputStream(resourcePath.get())) {
                        BufferedImage img = ImageIO.read(is);
                        if (img != null) {
                            LOGGER.info("Loaded texture from mod [{}]: {}",
                                    modContainer.getMetadata().getId(), entryPath);
                            return img;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("ModContainer strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 2: ClassLoader.getResource()
        try {
            var url = CompactOreResourceGen.class.getClassLoader().getResource(entryPath);
            if (url != null) {
                try (InputStream is = url.openStream()) {
                    BufferedImage img = ImageIO.read(is);
                    if (img != null) {
                        LOGGER.info("Loaded texture via classloader URL: {}", textureLoc);
                        return img;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("ClassLoader URL strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 3: ClassLoader.getResourceAsStream()
        try (InputStream is = CompactOreResourceGen.class.getClassLoader().getResourceAsStream(entryPath)) {
            if (is != null) {
                BufferedImage img = ImageIO.read(is);
                if (img != null) {
                    LOGGER.info("Loaded texture via classloader stream: {}", textureLoc);
                    return img;
                }
            }
        } catch (Exception e) {
            LOGGER.warn("ClassLoader stream strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        // Strategy 4: Thread context classloader
        try {
            ClassLoader tcl = Thread.currentThread().getContextClassLoader();
            if (tcl != null) {
                try (InputStream is = tcl.getResourceAsStream(entryPath)) {
                    if (is != null) {
                        BufferedImage img = ImageIO.read(is);
                        if (img != null) {
                            LOGGER.info("Loaded texture via context classloader: {}", textureLoc);
                            return img;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Context classloader strategy failed for {}: {}", textureLoc, e.getMessage());
        }

        LOGGER.warn("ALL 4 strategies failed for texture: {} (entryPath={})", textureLoc, entryPath);
        return null;
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  TEXTURE COMPOSITING
     * ══════════════════════════════════════════════════════════════════════ */

    private static BufferedImage generateCompactTexture(BufferedImage oreImg, BufferedImage rockImg,
                                                        int maxColorDiff) {
        int width = oreImg.getWidth();
        int height = Math.min(oreImg.getHeight(), width);

        BufferedImage borderlineLayer;
        BufferedImage definiteLayer;

        if (maxColorDiff < -2) {
            var pair = findOreLayerShadingAware(oreImg, rockImg, width, height);
            borderlineLayer = pair[0];
            definiteLayer = pair[1];
        } else if (maxColorDiff == -2) {
            definiteLayer = findOreLayerSimple(oreImg, rockImg, width, height, 30);
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        } else if (maxColorDiff == -1) {
            definiteLayer = findOreLayerExactMatch(oreImg, rockImg, width, height);
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        } else {
            definiteLayer = findOreLayerSimple(oreImg, rockImg, width, height, Math.max(maxColorDiff, 1));
            borderlineLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        }

        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);

        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();

        g.drawImage(oreImg.getSubimage(0, 0, width, height), 0, 0, null);

        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.drawImage(borderlineLayer, 0, 0, null);
        g.drawImage(borderlineLayer, offX, offY, null);
        g.drawImage(borderlineLayer, -offX, -offY, null);
        g.drawImage(borderlineLayer, offX, 0, null);
        g.setComposite(saved);

        g.drawImage(definiteLayer, 0, 0, null);
        g.drawImage(definiteLayer, offX, offY, null);
        g.drawImage(definiteLayer, -offX, -offY, null);
        g.drawImage(definiteLayer, offX, 0, null);

        g.dispose();
        return result;
    }

    private static BufferedImage[] findOreLayerShadingAware(BufferedImage oreImg, BufferedImage rockImg,
                                                             int width, int height) {
        int minR = 255, maxR = 0, minG = 255, maxG = 0, minB = 255, maxB = 0;
        long sumR = 0, sumG = 0, sumB = 0;
        int count = 0;

        for (int y = 0; y < Math.min(rockImg.getHeight(), rockImg.getWidth()); y++) {
            for (int x = 0; x < rockImg.getWidth(); x++) {
                int pixel = rockImg.getRGB(x, y);
                if ((pixel & 0xFF000000) == 0) continue;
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

        double separation = Math.sqrt(
                (double)(avgRockR - avgOreR) * (avgRockR - avgOreR) +
                (double)(avgRockG - avgOreG) * (avgRockG - avgOreG) +
                (double)(avgRockB - avgOreB) * (avgRockB - avgOreB)
        );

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
                    definite.setRGB(x, y, pixel);
                } else if (r < minR || r > maxR || g < minG || g > maxG || b < minB || b > maxB) {
                    borderline.setRGB(x, y, pixel);
                }
            }
        }

        return new BufferedImage[]{borderline, definite};
    }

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
     *  FALLBACK TEXTURES
     * ══════════════════════════════════════════════════════════════════════ */

    private static boolean isTextureEffectivelyUnchanged(BufferedImage original, BufferedImage result) {
        int w = original.getWidth();
        int h = Math.min(original.getHeight(), w);
        int diffPixels = 0;
        int totalPixels = w * h;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (original.getRGB(x, y) != result.getRGB(x, y)) diffPixels++;
            }
        }
        return diffPixels < totalPixels * 0.02;
    }

    private static BufferedImage generateFallbackTexture(BufferedImage oreImg) {
        int width = oreImg.getWidth();
        int height = Math.min(oreImg.getHeight(), width);
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                int a = (pixel >> 24) & 0xFF;
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;

                float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
                hsb[1] = Math.min(1.0f, hsb[1] * 1.30f);
                hsb[2] = Math.min(1.0f, hsb[2] * 1.05f);
                int rgb = java.awt.Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]);
                result.setRGB(x, y, (a << 24) | (rgb & 0x00FFFFFF));
            }
        }

        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = oreImg.getRGB(x, y);
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;

                float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
                if (hsb[1] > 0.15f) {
                    int destX = (x + offX) % width;
                    int destY = (y + offY) % height;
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

    private static BufferedImage generateColoredPlaceholder(String resourceName) {
        int w = 16, h = 16;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        int hash = resourceName.hashCode();
        float hue = (hash & 0xFFFF) / 65535f;
        float saturation = 0.55f + ((hash >> 16) & 0xFF) / 510f;
        float brightness = 0.6f + ((hash >> 24) & 0x7F) / 508f;
        int oreRgb = java.awt.Color.HSBtoRGB(hue, saturation, brightness);
        int oreR = (oreRgb >> 16) & 0xFF;
        int oreG = (oreRgb >> 8) & 0xFF;
        int oreB = oreRgb & 0xFF;

        Random rng = new Random(hash);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int noise = rng.nextInt(16) - 8;
                int base = 125 + noise;
                if ((y + (hash >> 4)) % 4 == 0) base -= 4;
                base = clamp(base);
                img.setRGB(x, y, (0xFF << 24) | (base << 16) | (base << 8) | base);
            }
        }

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

                if (p == 0 && px + 1 < w) {
                    int hr = clamp(oreR + 25);
                    int hg = clamp(oreG + 25);
                    int hb = clamp(oreB + 25);
                    img.setRGB(px + 1, py, (0xFF << 24) | (hr << 16) | (hg << 8) | hb);
                }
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
