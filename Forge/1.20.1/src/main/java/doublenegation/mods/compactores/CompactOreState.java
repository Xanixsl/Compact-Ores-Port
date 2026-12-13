package doublenegation.mods.compactores;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Live runtime snapshot of which base ore block IDs are disabled.
 * <p>
 * The authoritative source is the persisted {@code config/compactores/_disabled.json}
 * (written by the Ore Configuration screen). This class keeps an immutable,
 * volatile snapshot of that set so a {@link CompactOreBlock} can check
 * {@link #isDisabled(String)} on every drop/harvest without touching disk and
 * without a game restart.
 * <p>
 * The snapshot is loaded lazily on first access (so the next world join honors
 * the file even if {@link #reload()} was never called this session) and can be
 * refreshed immediately with {@link #reload()} after the screen persists a
 * change.
 * <p>
 * This only governs runtime behaviour (drops, harvesting, XP). Blocks/items are
 * never unregistered here; already-placed disabled blocks simply become inert.
 */
public final class CompactOreState {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Immutable snapshot; {@code null} means "not loaded from disk yet". */
    private static volatile Set<String> disabledBaseIds = null;

    private CompactOreState() {}

    private static Set<String> snapshot() {
        Set<String> local = disabledBaseIds;
        if (local == null) {
            synchronized (CompactOreState.class) {
                local = disabledBaseIds;
                if (local == null) {
                    local = loadFromDisk();
                    disabledBaseIds = local;
                    LOGGER.info("Compact Ores: runtime disabled-ore state initialized ({} disabled)", local.size());
                }
            }
        }
        return local;
    }

    private static Set<String> loadFromDisk() {
        try {
            Set<String> loaded = AutoDiscoveryCache.loadDisabled();
            if (loaded == null || loaded.isEmpty()) {
                return Collections.emptySet();
            }
            return Collections.unmodifiableSet(new LinkedHashSet<>(loaded));
        } catch (Exception e) {
            LOGGER.warn("Compact Ores: failed to read disabled-ore state: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    /**
     * Re-read the persisted disabled list from disk and atomically replace the
     * runtime snapshot. Call after persisting {@code _disabled.json}.
     */
    public static void reload() {
        Set<String> loaded = loadFromDisk();
        disabledBaseIds = loaded;
        LOGGER.info("Compact Ores: runtime disabled-ore state reloaded ({} disabled)", loaded.size());
    }

    /** @return the immutable set of disabled base block IDs (e.g. {@code "minecraft:coal_ore"}). */
    public static Set<String> getDisabledBaseBlockIds() {
        return snapshot();
    }

    /** @return true when the given base block ID is disabled at runtime. */
    public static boolean isDisabled(@Nullable String baseBlockId) {
        return baseBlockId != null && snapshot().contains(baseBlockId);
    }

    /** @return true when the given base block is disabled at runtime. */
    public static boolean isDisabled(@Nullable Block baseBlock) {
        if (baseBlock == null) return false;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(baseBlock);
        return id != null && isDisabled(id.toString());
    }

    /** ResourceLocation convenience overload of {@link #isDisabled(String)}. */
    public static boolean isDisabled(@Nullable ResourceLocation baseBlockId) {
        return baseBlockId != null && isDisabled(baseBlockId.toString());
    }

    /**
     * Replace the in-memory snapshot without writing to disk. Useful for tests
     * or for callers that already know the exact state.
     */
    public static void setDisabled(@Nullable Set<String> ids) {
        Set<String> copy = (ids == null || ids.isEmpty())
                ? Collections.emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<>(ids));
        disabledBaseIds = copy;
        LOGGER.info("Compact Ores: runtime disabled-ore state set ({} disabled)", copy.size());
    }
}
