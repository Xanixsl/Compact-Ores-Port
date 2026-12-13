package doublenegation.mods.compactores;

import doublenegation.mods.compactores.cachedb.CacheJson;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.Assert.*;

public class RegressionTest {

    @Test
    public void chunkIndexIsInvalidatedOnlyWhenFingerprintChanges() {
        CompactOreSavedData data = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(0, 0);

        assertFalse(data.contains(pos));
        assertTrue(data.mark(pos));
        assertTrue(data.contains(pos));

        // First fingerprint is a non-destructive migration from old saved data.
        assertFalse(data.ensureFingerprint("v1"));
        assertTrue(data.contains(pos));

        // Same settings keep the index.
        assertFalse(data.ensureFingerprint("v1"));
        assertTrue(data.contains(pos));

        // Changed settings make existing chunks eligible for retrogen again.
        assertTrue(data.ensureFingerprint("v2"));
        assertFalse(data.contains(pos));
    }

    @Test
    public void markMarksSavedDataDirty() {
        CompactOreSavedData data = new CompactOreSavedData();
        assertFalse(data.isDirty());
        assertTrue(data.mark(new ChunkPos(0, 0)));
        assertTrue(data.isDirty());
    }

    @Test
    public void chunkIndexAndFingerprintRoundTripThroughNbt() {
        CompactOreSavedData original = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(3, 9);
        original.mark(pos);
        original.ensureFingerprint("fingerprint-v1");

        CompoundTag tag = original.save(new CompoundTag());
        CompactOreSavedData loaded = CompactOreSavedData.load(tag);

        assertTrue(loaded.contains(pos));
        assertFalse(loaded.ensureFingerprint("fingerprint-v1"));
        assertTrue(loaded.contains(pos));
        assertTrue(loaded.ensureFingerprint("fingerprint-v2"));
        assertFalse(loaded.contains(pos));
    }

    @Test
    public void perOreFingerprintsRoundTripThroughNbt() {
        CompactOreSavedData original = new CompactOreSavedData();
        original.setOreFingerprint("compactore__minecraft__coal_ore", "v1");
        original.setOreFingerprint("compactore__minecraft__diamond_ore", "v2");

        CompoundTag tag = original.save(new CompoundTag());
        CompactOreSavedData loaded = CompactOreSavedData.load(tag);

        assertEquals("v1", loaded.oreFingerprint("compactore__minecraft__coal_ore"));
        assertEquals("v2", loaded.oreFingerprint("compactore__minecraft__diamond_ore"));
        assertEquals(2, loaded.oreFingerprintCount());
    }

    @Test
    public void oldSavedDataWithoutFingerprintMigratesWithoutLosingIndex() {
        CompoundTag old = new CompoundTag();
        old.putLongArray("chunks", new long[]{new ChunkPos(1, 2).toLong()});
        CompactOreSavedData loaded = CompactOreSavedData.load(old);

        assertTrue(loaded.contains(new ChunkPos(1, 2)));
        assertFalse(loaded.ensureFingerprint("new-fingerprint"));
        assertTrue(loaded.contains(new ChunkPos(1, 2)));
    }

    @Test
    public void perLevelIndexesAreIndependent() {
        CompactOreSavedData overworld = new CompactOreSavedData();
        CompactOreSavedData nether = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(4, -7);

        overworld.mark(pos);
        assertTrue(overworld.contains(pos));
        assertFalse(nether.contains(pos));
    }

    @Test
    public void dimensionIndexesAreIndependentInOneSavedData() {
        CompactOreSavedData data = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(8, 8);
        data.mark("minecraft:overworld", pos);
        assertTrue(data.contains("minecraft:overworld", pos));
        assertFalse(data.contains("minecraft:the_nether", pos));
        assertFalse(data.contains("minecraft:the_end", pos));
    }

    @Test
    public void oreFingerprintVersionRoundTrips() {
        CompactOreSavedData original = new CompactOreSavedData();
        original.setOreFingerprint("a", "old-format");
        assertTrue(original.save(new CompoundTag()).getInt("oreFingerprintVersion") == 0);

        original.setOreFingerprintVersion(2);
        CompactOreSavedData loaded = CompactOreSavedData.load(original.save(new CompoundTag()));
        assertEquals(2, loaded.getOreFingerprintVersion());
    }

    @Test
    public void legacyFingerprintValueShapeIsDetected() {
        CompactOreSavedData old = new CompactOreSavedData();
        old.setOreFingerprint("a", "minecraft:coal_ore|3|5|0.1|true|false|false");
        assertTrue(old.hasLegacyFingerprintValues());

        CompactOreSavedData current = new CompactOreSavedData();
        current.setOreFingerprint("a", "minecraft:coal_ore|3|5|0.1|true|false");
        assertFalse(current.hasLegacyFingerprintValues());
    }

    @Test
    public void dimensionChunksRoundTripThroughNbt() {
        CompactOreSavedData original = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(-4, 12);
        original.mark("minecraft:the_nether", pos);
        CompactOreSavedData loaded = CompactOreSavedData.load(original.save(new CompoundTag()));
        assertTrue(loaded.contains("minecraft:the_nether", pos));
        assertFalse(loaded.contains("minecraft:overworld", pos));
    }

    @Test
    public void legacyGlobalChunksRemainProcessedInAllDimensions() {
        CompactOreSavedData old = new CompactOreSavedData();
        ChunkPos pos = new ChunkPos(2, 2);
        old.mark(pos);
        assertTrue(old.contains("minecraft:overworld", pos));
        assertTrue(old.contains("minecraft:the_nether", pos));
        assertTrue(old.contains("minecraft:the_end", pos));
    }

    @Test
    public void failedCacheWriteReturnsFalseAndDoesNotReplaceTarget() throws Exception {
        Path dir = Files.createTempDirectory("compactores-test-");
        Path parentFile = dir.resolve("not-a-directory");
        Files.writeString(parentFile, "x");

        Path target = parentFile.resolve("db.json");
        assertFalse(CacheJson.write(target, Map.of("value", 1)));
        assertTrue(Files.isRegularFile(parentFile));
        assertEquals("x", Files.readString(parentFile));
    }

    @Test
    public void baselineDoesNotOverwriteExistingPerOreFingerprints() {
        CompactOreSavedData data = new CompactOreSavedData();
        data.setOreFingerprint("a", "old");
        data.baselineOreFingerprints(Map.of("a", "new", "b", "new"));
        assertEquals("old", data.oreFingerprint("a"));
        assertNull(data.oreFingerprint("b"));
    }
}
