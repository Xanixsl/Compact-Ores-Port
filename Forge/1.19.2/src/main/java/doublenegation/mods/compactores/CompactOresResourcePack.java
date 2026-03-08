package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/**
 * In-memory resource pack that provides dynamically generated blockstate,
 * model, and loot table JSON files for all registered compact ores.
 */
public class CompactOresResourcePack implements PackResources {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<ResourceLocation, String> resources = new HashMap<>();
    private final Map<ResourceLocation, String> dataResources = new HashMap<>();

    public CompactOresResourcePack(List<CompactOre> ores) {
        for (CompactOre ore : ores) {
            String name = ore.getResourceName();

            // Blockstate
            resources.put(new ResourceLocation(CompactOres.MOD_ID, "blockstates/" + name + ".json"),
                    generateBlockstate(name));

            // Block model
            resources.put(new ResourceLocation(CompactOres.MOD_ID, "models/block/" + name + ".json"),
                    generateBlockModel(name));

            // Item model
            resources.put(new ResourceLocation(CompactOres.MOD_ID, "models/item/" + name + ".json"),
                    generateItemModel(name));

            // Loot table (empty - drops handled by event)
            dataResources.put(new ResourceLocation(CompactOres.MOD_ID, "loot_tables/blocks/" + name + ".json"),
                    generateLootTable(name));
        }
        LOGGER.info("CompactOresResourcePack: Generated {} asset resources, {} data resources",
                resources.size(), dataResources.size());
    }

    private String generateBlockstate(String name) {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> variants = new LinkedHashMap<>();
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("model", CompactOres.MOD_ID + ":block/" + name);
        variants.put("", model);
        root.put("variants", variants);
        return GSON.toJson(root);
    }

    private String generateBlockModel(String name) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("parent", "minecraft:block/cube_all");
        Map<String, String> textures = new LinkedHashMap<>();
        textures.put("all", CompactOres.MOD_ID + ":block/" + name);
        root.put("textures", textures);
        return GSON.toJson(root);
    }

    private String generateItemModel(String name) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("parent", CompactOres.MOD_ID + ":block/" + name);
        return GSON.toJson(root);
    }

    private String generateLootTable(String name) {
        // Empty loot table - drops are handled in the block break event
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "minecraft:block");
        root.put("pools", Collections.emptyList());
        return GSON.toJson(root);
    }

    /* ── PackResources implementation (1.19.2 API) ──────────────────── */

    @Override
    public InputStream getRootResource(String path) throws IOException {
        throw new IOException("No root resource: " + path);
    }

    @Override
    public InputStream getResource(PackType type, ResourceLocation location) throws IOException {
        Map<ResourceLocation, String> map = type == PackType.CLIENT_RESOURCES ? resources : dataResources;
        String content = map.get(location);
        if (content != null) {
            return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
        }
        throw new IOException("Resource not found: " + location);
    }

    @Override
    public boolean hasResource(PackType type, ResourceLocation location) {
        Map<ResourceLocation, String> map = type == PackType.CLIENT_RESOURCES ? resources : dataResources;
        return map.containsKey(location);
    }

    @Override
    public Collection<ResourceLocation> getResources(PackType type, String namespace, String path,
                                                      Predicate<ResourceLocation> filter) {
        if (!CompactOres.MOD_ID.equals(namespace)) return Collections.emptyList();

        Map<ResourceLocation, String> map = type == PackType.CLIENT_RESOURCES ? resources : dataResources;
        List<ResourceLocation> result = new ArrayList<>();
        for (ResourceLocation loc : map.keySet()) {
            if (loc.getNamespace().equals(namespace) && loc.getPath().startsWith(path) && filter.test(loc)) {
                result.add(loc);
            }
        }
        return result;
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return Set.of(CompactOres.MOD_ID);
    }

    @Nullable
    @Override
    public <T> T getMetadataSection(MetadataSectionSerializer<T> deserializer) {
        return null;
    }

    @Override
    public String getName() {
        return "compactores_generated";
    }

    @Override
    public void close() {
    }
}
