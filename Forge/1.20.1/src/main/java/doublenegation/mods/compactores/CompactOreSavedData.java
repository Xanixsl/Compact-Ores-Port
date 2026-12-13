package doublenegation.mods.compactores;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Persistent per-world retrogen completion index. */
public class CompactOreSavedData extends SavedData {
    private static final String KEY = "compactores_retrogen";
    /** Legacy global index from pre-dimension builds. Treated as processed everywhere. */
    private final Set<Long> generated = new HashSet<>();
    /** New index: dimension id -> chunk longs. */
    private final Map<String, Set<Long>> dimensionChunks = new HashMap<>();
    private String fingerprint = "";
    private int oreFingerprintVersion = 0;
    private final Map<String, String> oreFingerprints = new HashMap<>();

    public static CompactOreSavedData load(CompoundTag tag) {
        CompactOreSavedData data = new CompactOreSavedData();
        for (long packed : tag.getLongArray("chunks")) data.generated.add(packed);
        data.fingerprint = tag.getString("fingerprint");
        data.oreFingerprintVersion = tag.getInt("oreFingerprintVersion");
        CompoundTag oreTags = tag.getCompound("oreFingerprints");
        for (String key : oreTags.getAllKeys()) {
            data.oreFingerprints.put(key, oreTags.getString(key));
        }
        CompoundTag dimensionTags = tag.getCompound("dimensionChunks");
        for (String key : dimensionTags.getAllKeys()) {
            Set<Long> chunks = new HashSet<>();
            for (long packed : dimensionTags.getLongArray(key)) chunks.add(packed);
            data.dimensionChunks.put(key, chunks);
        }
        return data;
    }

    public static CompactOreSavedData get(net.minecraft.server.level.ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                CompactOreSavedData::load, CompactOreSavedData::new, KEY);
    }

    /**
     * Reset the per-level processed index when retrogen settings changed.
     * Old-format data has no fingerprint and is migrated without wiping the
     * existing index.
     */
    public boolean ensureFingerprint(String current) {
        if (current == null) current = "";
        if (fingerprint.isEmpty()) {
            fingerprint = current;
            setDirty();
            return false;
        }
        if (!fingerprint.equals(current)) {
            generated.clear();
            fingerprint = current;
            setDirty();
            return true;
        }
        return false;
    }

    public boolean hasLegacyFingerprintValues() {
        for (String value : oreFingerprints.values()) {
            if (value == null) continue;
            int pipes = 0;
            for (int i = 0; i < value.length(); i++) {
                if (value.charAt(i) == '|') pipes++;
            }
            if (pipes > 5) return true; // old format included lateGeneration
        }
        return false;
    }
    public int getOreFingerprintVersion() {
        return oreFingerprintVersion;
    }

    public void setOreFingerprintVersion(int version) {
        if (oreFingerprintVersion != version) {
            oreFingerprintVersion = version;
            setDirty();
        }
    }

    public int oreFingerprintCount() {
        return oreFingerprints.size();
    }

    public String oreFingerprint(String id) {
        return oreFingerprints.get(id);
    }

    public void setOreFingerprint(String id, String value) {
        if (id == null) return;
        if (!java.util.Objects.equals(value, oreFingerprints.put(id, value))) {
            setDirty();
        }
    }

    public void setAllOreFingerprints(Map<String, String> values) {
        oreFingerprints.clear();
        if (values != null) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    oreFingerprints.put(e.getKey(), e.getValue());
                }
            }
        }
        setDirty();
    }

    /** Old worlds with a chunk index but no per-ore data: adopt current state. */
    public void baselineOreFingerprints(Map<String, String> values) {
        if (!oreFingerprints.isEmpty()) return;
        setAllOreFingerprints(values);
    }

    public boolean contains(String dimensionId, ChunkPos pos) {
        long packed = pos.toLong();
        if (generated.contains(packed)) return true; // legacy global index
        Set<Long> chunks = dimensionChunks.get(dimensionId);
        return chunks != null && chunks.contains(packed);
    }

    public boolean mark(String dimensionId, ChunkPos pos) {
        long packed = pos.toLong();
        Set<Long> chunks = dimensionChunks.computeIfAbsent(dimensionId, k -> new HashSet<>());
        if (chunks.add(packed)) {
            setDirty();
            return true;
        }
        return false;
    }

    /** Legacy compatibility helpers; new worldgen uses dimension-aware methods. */
    public boolean contains(ChunkPos pos) {
        return generated.contains(pos.toLong());
    }

    public boolean mark(ChunkPos pos) {
        if (generated.add(pos.toLong())) {
            setDirty();
            return true;
        }
        return false;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] values = generated.stream().mapToLong(Long::longValue).toArray();
        tag.putLongArray("chunks", values);
        tag.putString("fingerprint", fingerprint);
        CompoundTag oreTags = new CompoundTag();
        for (Map.Entry<String, String> e : oreFingerprints.entrySet()) {
            oreTags.putString(e.getKey(), e.getValue());
        }
        tag.put("oreFingerprints", oreTags);
        tag.putInt("oreFingerprintVersion", oreFingerprintVersion);
        CompoundTag dimensionTags = new CompoundTag();
        for (Map.Entry<String, Set<Long>> e : dimensionChunks.entrySet()) {
            long[] packed = e.getValue().stream().mapToLong(Long::longValue).toArray();
            dimensionTags.putLongArray(e.getKey(), packed);
        }
        tag.put("dimensionChunks", dimensionTags);
        return tag;
    }
}
