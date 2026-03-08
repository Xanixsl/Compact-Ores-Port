package doublenegation.mods.compactores.config;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.file.FileConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Parses a single TOML config file.
 * Sections: "!global" for global overrides, "!local" for file-local defaults,
 * everything else is an ore definition (key = base block ResourceLocation).
 */
public class ConfigFile {

    private static final Logger LOGGER = LogManager.getLogger();

    private final String fileName;
    private final Map<String, Object> globalConfig = new HashMap<>();
    private final Map<String, Object> localConfig = new HashMap<>();
    private final Map<String, Map<String, Object>> ores = new LinkedHashMap<>();

    public ConfigFile(Path path) {
        this.fileName = path.getFileName().toString().replace(".toml", "");
        try (FileConfig fc = FileConfig.of(path)) {
            fc.load();
            for (var entry : fc.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();

                if ("!global".equals(key) && value instanceof Config cfg) {
                    for (var ge : cfg.entrySet()) {
                        globalConfig.put(ge.getKey(), ge.getValue());
                    }
                } else if ("!local".equals(key) && value instanceof Config cfg) {
                    for (var le : cfg.entrySet()) {
                        localConfig.put(le.getKey(), le.getValue());
                    }
                } else if (value instanceof Config cfg) {
                    String resolvedKey = resolveResourceLocation(key);
                    Map<String, Object> oreConfig = new HashMap<>();
                    for (var oe : cfg.entrySet()) {
                        oreConfig.put(oe.getKey(), oe.getValue());
                    }
                    ores.put(resolvedKey, oreConfig);
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load config file: {}", path, e);
        }
    }

    /**
     * Resolve extended resource location syntax:
     * - "example_resource" => "minecraft:example_resource"
     * - ":example_resource" => "{filename}:example_resource"
     * - "mod:example_resource" => "mod:example_resource"
     */
    private String resolveResourceLocation(String key) {
        if (key.startsWith(":")) {
            return fileName + key;
        } else if (!key.contains(":")) {
            return "minecraft:" + key;
        }
        return key;
    }

    public String getFileName() { return fileName; }
    public boolean hasGlobalConfig() { return !globalConfig.isEmpty(); }
    public Map<String, Object> getGlobalConfig() { return globalConfig; }
    public Map<String, Object> getLocalConfig() { return localConfig; }
    public Map<String, Map<String, Object>> getOres() { return ores; }

    public Object getGlobalConfigValue(String key) {
        return globalConfig.get(key);
    }

    public Object getLocalConfigValue(String key) {
        return localConfig.get(key);
    }

    public Object getOreConfigValue(String oreKey, String configKey) {
        Map<String, Object> oreConfig = ores.get(oreKey);
        return oreConfig != null ? oreConfig.get(configKey) : null;
    }
}
