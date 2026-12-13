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
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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
     * Bumped whenever the texture-compositing algorithm changes so an old
     * on-disk pack with a matching ore list is not reused with stale PNGs.
     */
    private static final String FINGERPRINT_VERSION = "compactores-rp-v2";

    /**
     * Single-flight guard. Generation, writes and pruning all happen under this
     * monitor so two callers (commonSetup worker thread, /compactores reload,
     * config screens) can never rewrite the pack concurrently. File writes are
     * additionally atomic (temp file + atomic move) so a resource-pack reader
     * sees either the previous complete file or the new one, never a partial.
     */
    private static final Object GENERATION_LOCK = new Object();

    // ── GT ore overlay texture cache ──────────────────────────────────
    private static BufferedImage cachedGTOverlay = null;
    private static boolean gtOverlayLoadAttempted = false;

    /** Force full regeneration on next call (used by /compactores reload). */
    public static void invalidateCache() {
        cachedGTOverlay = null;
        gtOverlayLoadAttempted = false;
    }

    /**
     * Generate all resource JSONs and texture PNGs for the given ores.
     * Uses a content-digest cache: if the generation inputs are unchanged since
     * the last run AND every expected artifact still exists on disk, the
     * expensive texture generation is skipped for instant startup.
     */
    public static Path generateResourcePack(List<CompactOre> ores) {
        return generateResourcePack(ores, false);
    }

    /**
     * Generate resource pack, optionally forcing full regeneration.
     * The whole operation is single-flight: callers serialize on
     * {@link #GENERATION_LOCK} so the pack is never rewritten concurrently.
     * @param forceRegenerate if true, ignore cache and regenerate everything
     */
    public static Path generateResourcePack(List<CompactOre> ores, boolean forceRegenerate) {
        synchronized (GENERATION_LOCK) {
            return generateResourcePackLocked(ores, forceRegenerate);
        }
    }

    private static Path generateResourcePackLocked(List<CompactOre> ores, boolean forceRegenerate) {
        Path rpRoot = FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("resourcepack");

        try {
            // ── Content-digest cache check ─────────────────────────────
            String fingerprint = computeFingerprint(ores);
            Path fingerprintFile = FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_resourcepack_hash.txt");

            if (!forceRegenerate && cacheIsValid(rpRoot, fingerprintFile, fingerprint, ores)) {
                LOGGER.info("Compact Ores Port: Resource pack cache valid ({} ores, sha256={}), skipping regeneration",
                        ores.size(), fingerprint.substring(0, 12));
                return rpRoot;
            }

            long startTime = System.currentTimeMillis();
            LOGGER.info("Compact Ores Port: Generating resource pack for {} ores...", ores.size());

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

            // Remove artifacts left over from a previous (larger) ore list.
            pruneStaleArtifacts(rpRoot, ores);

            // ── Save fingerprint last: the cache only becomes valid once every
            //    artifact write has landed, so a crash mid-generation cannot
            //    leave a matching digest over an incomplete pack. ──
            try {
                Files.createDirectories(fingerprintFile.getParent());
                writeStringAtomically(fingerprintFile, fingerprint);
            } catch (Exception e) {
                LOGGER.warn("Failed to save resource pack fingerprint: {}", e.getMessage());
            }

            long elapsed = System.currentTimeMillis() - startTime;
            LOGGER.info("Compact Ores Port: Generated resource pack at {} ({} ores, {}ms)", rpRoot, ores.size(), elapsed);
            return rpRoot;

        } catch (IOException e) {
            LOGGER.error("Failed to generate resource pack", e);
            return rpRoot;
        }
    }

    /**
     * A cached pack is only reusable when the stored content digest matches AND
     * every artifact the current ore list should have generated is present.
     * A single surviving PNG is not sufficient evidence of a complete pack.
     */
    private static boolean cacheIsValid(Path rpRoot, Path fingerprintFile, String fingerprint, List<CompactOre> ores) {
        if (!Files.isRegularFile(fingerprintFile)) return false;
        try {
            if (!fingerprint.equals(Files.readString(fingerprintFile).trim())) return false;
        } catch (Exception e) {
            LOGGER.debug("Cache fingerprint read failed, will regenerate: {}", e.getMessage());
            return false;
        }
        return allArtifactsPresent(rpRoot, ores);
    }

    /** Return true only if every expected generated artifact exists on disk. */
    private static boolean allArtifactsPresent(Path rpRoot, List<CompactOre> ores) {
        if (!Files.isRegularFile(rpRoot.resolve("pack.mcmeta"))) return false;
        Path assets = rpRoot.resolve("assets").resolve(CompactOres.MOD_ID);
        Path loot = rpRoot.resolve("data").resolve(CompactOres.MOD_ID).resolve("loot_tables/blocks");
        for (CompactOre ore : ores) {
            String name = ore.getResourceName();
            if (!Files.isRegularFile(assets.resolve("blockstates").resolve(name + ".json"))) return false;
            if (!Files.isRegularFile(assets.resolve("models/block").resolve(name + ".json"))) return false;
            if (!Files.isRegularFile(assets.resolve("models/item").resolve(name + ".json"))) return false;
            if (!Files.isRegularFile(loot.resolve(name + ".json"))) return false;
            if (ore.isGenerateTexture()
                    && !Files.isRegularFile(assets.resolve("textures/block").resolve(name + ".png"))) return false;
        }
        return Files.isRegularFile(rpRoot.resolve("data/minecraft/tags/blocks/mineable/pickaxe.json"));
    }

    /**
     * Delete generated files that belong to no ore in the current list so a
     * removed ore cannot leave a broken model/blockstate/atlas entry behind.
     * Only the directories and extensions owned by this generator are touched.
     */
    private static void pruneStaleArtifacts(Path rpRoot, List<CompactOre> ores) {
        Set<String> jsonNames = new HashSet<>();
        Set<String> pngNames = new HashSet<>();
        for (CompactOre ore : ores) {
            String name = ore.getResourceName();
            jsonNames.add(name + ".json");
            if (ore.isGenerateTexture()) pngNames.add(name + ".png");
        }

        Path assets = rpRoot.resolve("assets").resolve(CompactOres.MOD_ID);
        pruneDirectory(assets.resolve("blockstates"), jsonNames);
        pruneDirectory(assets.resolve("models/block"), jsonNames);
        pruneDirectory(assets.resolve("models/item"), jsonNames);
        pruneDirectory(rpRoot.resolve("data").resolve(CompactOres.MOD_ID).resolve("loot_tables/blocks"), jsonNames);
        pruneDirectory(assets.resolve("textures/block"), pngNames);
    }

    /** Delete regular {@code .json}/{@code .png} files inside {@code dir} not in {@code keep}. */
    private static void pruneDirectory(Path dir, Set<String> keep) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                String fileName = file.getFileName().toString();
                if (keep.contains(fileName)) return;
                if (!fileName.endsWith(".json") && !fileName.endsWith(".png")) return;
                try {
                    Files.deleteIfExists(file);
                    LOGGER.info("Compact Ores Port: Pruned stale generated file {}", fileName);
                } catch (IOException e) {
                    LOGGER.warn("Failed to prune stale generated file {}: {}", file, e.getMessage());
                }
            });
        } catch (IOException e) {
            LOGGER.debug("Failed to scan {} for stale generated files: {}", dir, e.getMessage());
        }
    }

    /**
     * Compute a deterministic SHA-256 content digest of everything that affects
     * the generated pack: the algorithm version plus each ore's resource name,
     * texture paths, colour-diff mode and generate-texture flag. A 32-bit
     * {@code List.hashCode()} is too weak — a collision would silently reuse
     * stale textures — so a cryptographic digest is used instead.
     */
    private static String computeFingerprint(List<CompactOre> ores) {
        List<String> parts = new ArrayList<>();
        for (CompactOre ore : ores) {
            parts.add(ore.getResourceName() + "\u0000"
                    + (ore.getOreTexture() != null ? ore.getOreTexture() : "")  + "\u0000"
                    + (ore.getRockTexture() != null ? ore.getRockTexture() : "") + "\u0000"
                    + ore.getMaxOreLayerColorDiff() + "\u0000"
                    + ore.isGenerateTexture());
        }
        Collections.sort(parts);

        StringBuilder canonical = new StringBuilder(FINGERPRINT_VERSION);
        canonical.append('\n').append(parts.size()).append('\n');
        for (String part : parts) {
            canonical.append(part).append('\n');
        }
        return sha256Hex(canonical.toString());
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required by the JRE spec; this should never happen.
            throw new IllegalStateException("SHA-256 unavailable", e);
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
                    CompactTexture compact = generateCompactTexture(oreImg, rockImg,
                            ore.getMaxOreLayerColorDiff());
                    BufferedImage result = compact.image;

                    // Decide against the correct baseline: whether any ore layer was
                    // recovered from the (rock-based) composite. Comparing the output
                    // to the raw ore texture is wrong now that the rock texture is the
                    // base — a transparent ore overlay would always look "changed" even
                    // when zero ore pixels were detected, while a monolithic ore whose
                    // every pixel is classified as ore would be treated as unchanged.
                    if (!compact.meaningfulOreLayer) {
                        LOGGER.info("Ore layer detection produced no usable ore layer for {} — using fallback shimmer",
                                ore.getResourceName());
                        result = generateFallbackTexture(oreImg);
                        fallbacks++;
                    }

                    writePngAtomically(result, texturePath);
                    generated++;
                } else if (oreImg != null) {
                    // Rock texture missing or failed to load — use fallback shimmer
                    LOGGER.info("Rock texture unavailable for {} — using fallback shimmer texture",
                            ore.getResourceName());
                    BufferedImage result = generateFallbackTexture(oreImg);
                    writePngAtomically(result, texturePath);
                    generated++;
                    fallbacks++;
                } else if (rockImg != null) {
                    // Ore texture unavailable (e.g. GT runtime textures) but rock IS available.
                    // Generate a compact-style texture: rock base + synthetic ore specks + 4-offset overlay.
                    // This matches the visual style of the standard compact ore algorithm.
                    LOGGER.info("Ore texture unavailable for {} — generating compact-style placeholder with rock base",
                            ore.getResourceName());
                    BufferedImage result = generateCompactPlaceholder(rockImg, ore.getResourceName());
                    writePngAtomically(result, texturePath);
                    generated++;
                    fallbacks++;
                } else {
                    // Neither ore nor rock texture available — absolute last resort
                    LOGGER.warn("No source textures for {}: ore={}, rock={} — generating colored placeholder",
                            ore.getResourceName(), ore.getOreTexture(), ore.getRockTexture());
                    BufferedImage result = generateCompactPlaceholderNoRock(ore.getResourceName());
                    writePngAtomically(result, texturePath);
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
     * Result of {@link #generateCompactTexture}: the composited image plus
     * whether the detector actually recovered a usable ore layer.
     */
    private static final class CompactTexture {
        final BufferedImage image;
        final boolean meaningfulOreLayer;

        CompactTexture(BufferedImage image, boolean meaningfulOreLayer) {
            this.image = image;
            this.meaningfulOreLayer = meaningfulOreLayer;
        }
    }

    /**
     * Generate the compact ore texture matching the original mod's algorithm.
     */
    private static CompactTexture generateCompactTexture(BufferedImage oreImg, BufferedImage rockImg,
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

        boolean meaningful = hasMeaningfulOreLayer(oreImg, borderlineLayer, definiteLayer, width, height);

        // Compute offsets (original: max(1, size/16))
        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);

        // Build result using Graphics2D compositing (exactly like the original)
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();

        // Step 1: Draw the rock/background texture as the base.
        // Some mods (e.g. Basic Nether Ores / Basic End Ores) ship ore
        // textures as transparent overlays. Using the ore image as the base
        // left that transparent background intact, so the compact block was
        // see-through in hand and showed a solid colour in world.
        g.drawImage(rockImg, 0, 0, width, height, null);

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
        return new CompactTexture(result, meaningful);
    }

    /**
     * Decide whether the detector recovered a usable ore layer, measured against
     * the correct baseline (the no-op composition, which is the rock texture).
     *
     * <ul>
     *   <li>Zero detected pixels means the output would equal the rock baseline
     *       (e.g. a transparent ore overlay whose blobs all fall inside the rock
     *       RGB range). That is undetectable → shimmer fallback.</li>
     *   <li>A fully opaque ore whose every pixel is classified as ore is
     *       monolithic: overlaying it merely reproduces the original block, so it
     *       yields no visual compaction → shimmer fallback.</li>
     *   <li>A solid texture that recovers &lt;2% of its pixels is effectively
     *       unchanged.</li>
     * </ul>
     * A transparent ore overlay with any recovered blob stays meaningful (the
     * rock-base background fix keeps the composite opaque), so overlay-based
     * mods are not pushed into the see-through shimmer fallback.
     */
    private static boolean hasMeaningfulOreLayer(BufferedImage oreImg, BufferedImage borderline,
                                                 BufferedImage definite, int width, int height) {
        int total = width * height;
        int opaqueOre = 0;
        int detected = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (((oreImg.getRGB(x, y) >>> 24) & 0xFF) != 0) {
                    opaqueOre++;
                }
                boolean detectedHere = (((borderline.getRGB(x, y) >>> 24) & 0xFF) != 0)
                        || (((definite.getRGB(x, y) >>> 24) & 0xFF) != 0);
                if (detectedHere) detected++;
            }
        }

        // Nothing recovered: the composite would be the bare rock baseline.
        if (detected == 0) return false;

        boolean solid = opaqueOre >= total * 0.98;
        if (solid) {
            // Monolithic ore: the whole solid block was classified as ore, so the
            // overlay merely reproduces the original texture → no compaction.
            if (detected >= opaqueOre * 0.98) return false;
            // Solid texture with a near-zero ore fraction is effectively unchanged.
            return detected >= total * 0.02;
        }

        // Transparent ore overlay: any recovered blob is a real layer on top of the
        // rock base, and the rock-base background fix keeps the result opaque.
        return true;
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
     *  COMPACT-STYLE PLACEHOLDER — when ore PNG is unavailable
     *  (e.g. GregTech runtime-generated textures)
     *
     *  Uses the ROCK texture (always available: stone/deepslate/granite)
     *  as the base, then generates synthetic ore specks in a deterministic
     *  colour and applies the exact same 4-offset compact overlay effect
     *  used by the standard algorithm.
     *
     *  Result: visually indistinguishable from a "real" compact ore —
     *  same layered, dense ore-vein style as all other compact ores.
     * ══════════════════════════════════════════════════════════════════════ */

    /**
     * Try to load GT CEu's ore overlay textures from the JAR.
     * GT stores overlay PNGs at assets/gtceu/textures/block/material_set/<set>/ore.png
     * These are white-ish shapes on transparent background, tinted at runtime.
     * We cache the first one found and reuse for all GT ores.
     */
    private static BufferedImage getGTOreOverlay() {
        if (!gtOverlayLoadAttempted) {
            gtOverlayLoadAttempted = true;
            // GT CEU stores overlays at: assets/gtceu/textures/block/material_sets/<set>/ore.png
            // Note: "material_sets" (plural) — not "material_set"
            String[] sets = {"dull", "rough", "diamond", "fine", "flint",
                    "lapis", "lignite", "quartz", "paper", "powder"};
            for (String set : sets) {
                cachedGTOverlay = loadTextureExact("gtceu:block/material_sets/" + set + "/ore");
                if (cachedGTOverlay != null) {
                    LOGGER.info("Loaded GT ore overlay from material_sets/{}/ore", set);
                    break;
                }
            }
            if (cachedGTOverlay == null) {
                LOGGER.info("GT ore overlay not found, using procedural generation");
            }
        }
        return cachedGTOverlay;
    }

    /**
     * Generate a compact-style placeholder when the ore texture is unavailable
     * but the rock texture IS available (the common GT ore case).
     * <p>
     * Strategy: try to load GT's ore overlay PNG, tint it with a unique color,
     * composite onto rock, then apply standard compact 4-offset overlay.
     * If GT overlay unavailable, falls back to procedural ore specks.
     */
    private static BufferedImage generateCompactPlaceholder(BufferedImage rockImg, String resourceName) {
        int width = rockImg.getWidth();
        int height = Math.min(rockImg.getHeight(), width);

        // Derive deterministic ore colour from resource name
        int hash = resourceName.hashCode();
        Random rng = new Random(hash);
        float hue = (hash & 0xFFFF) / 65535f;
        float saturation = 0.55f + rng.nextFloat() * 0.40f;  // 0.55–0.95
        float brightness = 0.55f + rng.nextFloat() * 0.30f;  // 0.55–0.85
        int oreRgb = java.awt.Color.HSBtoRGB(hue, saturation, brightness);
        int oreR = (oreRgb >> 16) & 0xFF;
        int oreG = (oreRgb >> 8) & 0xFF;
        int oreB = oreRgb & 0xFF;

        // Step 1: Build synthetic ore texture = rock base + ore vein layer
        BufferedImage syntheticOre = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        BufferedImage oreLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        // Copy rock as base
        Graphics2D gSynth = syntheticOre.createGraphics();
        gSynth.drawImage(rockImg.getSubimage(0, 0, width, height), 0, 0, null);

        // Try to use GT ore overlay for authentic vein shape
        BufferedImage overlay = getGTOreOverlay();
        if (overlay != null) {
            // Tint the GT overlay with our ore color, then composite onto rock
            int ow = overlay.getWidth();
            int oh = Math.min(overlay.getHeight(), ow);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int pixel = overlay.getRGB(x % ow, y % oh);
                    int a = (pixel >> 24) & 0xFF;
                    if (a < 10) continue; // skip transparent pixels (rock-showing-through areas)
                    int r = (pixel >> 16) & 0xFF;
                    int g = (pixel >> 8) & 0xFF;
                    int b = pixel & 0xFF;
                    // Multiply blend: white overlay x tint = tint color at full strength
                    r = clamp(r * oreR / 255);
                    g = clamp(g * oreG / 255);
                    b = clamp(b * oreB / 255);
                    int tinted = (a << 24) | (r << 16) | (g << 8) | b;
                    oreLayer.setRGB(x, y, tinted);
                }
            }
            // Draw tinted overlay on rock (alpha compositing)
            gSynth.drawImage(oreLayer, 0, 0, null);
        } else {
            // Procedural fallback: generate organic ore clusters on rock
            int clusterCount = 3 + rng.nextInt(3);
            for (int c = 0; c < clusterCount; c++) {
                int cx = 1 + rng.nextInt(Math.max(1, width - 2));
                int cy = 1 + rng.nextInt(Math.max(1, height - 2));
                int clusterSize = 3 + rng.nextInt(5);
                for (int p = 0; p < clusterSize; p++) {
                    int px = cx + rng.nextInt(3) - 1;
                    int py = cy + rng.nextInt(3) - 1;
                    if (px < 0 || px >= width || py < 0 || py >= height) continue;
                    int nr = clamp(oreR + rng.nextInt(30) - 15);
                    int ng = clamp(oreG + rng.nextInt(30) - 15);
                    int nb = clamp(oreB + rng.nextInt(30) - 15);
                    int pixel = (0xFF << 24) | (nr << 16) | (ng << 8) | nb;
                    syntheticOre.setRGB(px, py, pixel);
                    oreLayer.setRGB(px, py, pixel);
                    // Shadow for depth
                    if (py + 1 < height && rng.nextFloat() < 0.4f) {
                        int shadow = (0xFF << 24) | (clamp(nr - 25) << 16) | (clamp(ng - 25) << 8) | clamp(nb - 25);
                        syntheticOre.setRGB(px, py + 1, shadow);
                        oreLayer.setRGB(px, py + 1, shadow);
                    }
                }
            }
        }
        gSynth.dispose();

        // Step 2: Apply standard compact 4-offset overlay effect
        int offX = Math.max(1, width / 16);
        int offY = Math.max(1, height / 16);

        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.drawImage(syntheticOre, 0, 0, null);
        g.drawImage(oreLayer, 0, 0, null);
        g.drawImage(oreLayer, offX, offY, null);
        g.drawImage(oreLayer, -offX, -offY, null);
        g.drawImage(oreLayer, offX, 0, null);
        g.dispose();
        return result;
    }

    /**
     * Absolute last resort: no ore AND no rock texture available.
     * Uses GT overlay if possible, otherwise procedural generation.
     * Always applies compact 4-offset overlay for consistent style.
     */
    private static BufferedImage generateCompactPlaceholderNoRock(String resourceName) {
        // Load vanilla stone as synthetic rock base
        BufferedImage stoneImg = loadTextureExact("minecraft:block/stone");
        if (stoneImg != null) {
            return generateCompactPlaceholder(stoneImg, resourceName);
        }

        // True last resort: procedural stone + ore specks
        int w = 16, h = 16;
        int hash = resourceName.hashCode();
        Random rng = new Random(hash);
        float hue = (hash & 0xFFFF) / 65535f;
        int oreRgb = java.awt.Color.HSBtoRGB(hue, 0.65f, 0.65f);
        int oreR = (oreRgb >> 16) & 0xFF;
        int oreG = (oreRgb >> 8) & 0xFF;
        int oreB = oreRgb & 0xFF;

        BufferedImage base = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        BufferedImage oreLayer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int grey = clamp(125 + rng.nextInt(16) - 8);
                base.setRGB(x, y, (0xFF << 24) | (grey << 16) | (grey << 8) | grey);
            }

        BufferedImage overlay = getGTOreOverlay();
        if (overlay != null) {
            int ow = overlay.getWidth();
            int oh = Math.min(overlay.getHeight(), ow);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int pixel = overlay.getRGB(x % ow, y % oh);
                    int a = (pixel >> 24) & 0xFF;
                    if (a < 10) continue;
                    int r = clamp(((pixel >> 16) & 0xFF) * oreR / 255);
                    int g = clamp(((pixel >> 8) & 0xFF) * oreG / 255);
                    int b = clamp((pixel & 0xFF) * oreB / 255);
                    int tinted = (a << 24) | (r << 16) | (g << 8) | b;
                    oreLayer.setRGB(x, y, tinted);
                }
        } else {
            int clusterCount = 3 + rng.nextInt(3);
            for (int c = 0; c < clusterCount; c++) {
                int cx = 1 + rng.nextInt(w - 2), cy = 1 + rng.nextInt(h - 2);
                for (int p = 0; p < 3 + rng.nextInt(5); p++) {
                    int px = cx + rng.nextInt(3) - 1, py = cy + rng.nextInt(3) - 1;
                    if (px < 0 || px >= w || py < 0 || py >= h) continue;
                    int pixel = (0xFF << 24) | (clamp(oreR + rng.nextInt(30) - 15) << 16)
                              | (clamp(oreG + rng.nextInt(30) - 15) << 8) | clamp(oreB + rng.nextInt(30) - 15);
                    base.setRGB(px, py, pixel);
                    oreLayer.setRGB(px, py, pixel);
                }
            }
        }

        // Draw overlay on base via Graphics2D
        Graphics2D gBase = base.createGraphics();
        gBase.drawImage(oreLayer, 0, 0, null);
        gBase.dispose();

        BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.drawImage(base, 0, 0, null);
        g.drawImage(oreLayer, 0, 0, null);
        g.drawImage(oreLayer, 1, 1, null);
        g.drawImage(oreLayer, -1, -1, null);
        g.drawImage(oreLayer, 1, 0, null);
        g.dispose();
        LOGGER.info("Generated compact-style placeholder (no rock) for {}", resourceName);
        return result;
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
        // Self-contained item model (not parent-chain to our block model)
        // Fixes inventory/creative rendering for Phase 2 ores
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("parent", "minecraft:block/cube_all");
        model.put("textures", Map.of("all", modId + ":block/" + name));
        return model;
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
        writeStringAtomically(path, GSON.toJson(data));
    }

    /* ══════════════════════════════════════════════════════════════════════
     *  ATOMIC FILE WRITES
     *  Each artifact is written to a sibling temp file and then moved into
     *  place atomically. Combined with the single-flight generation lock this
     *  means a resource-pack reader observes either the previous complete file
     *  or the new complete file — never a half-written/truncated artifact.
     * ══════════════════════════════════════════════════════════════════════ */

    private static void writeStringAtomically(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = tempFileFor(path);
        try {
            Files.writeString(tmp, content);
            moveAtomically(tmp, path);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void writePngAtomically(BufferedImage image, Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = tempFileFor(path);
        try {
            if (!ImageIO.write(image, "PNG", tmp.toFile())) {
                throw new IOException("No PNG writer available for " + path.getFileName());
            }
            moveAtomically(tmp, path);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static Path tempFileFor(Path target) {
        Path parent = target.getParent();
        try {
            return Files.createTempFile(parent, target.getFileName().toString() + ".", ".tmp");
        } catch (IOException e) {
            return parent.resolve(target.getFileName() + ".tmp");
        }
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
