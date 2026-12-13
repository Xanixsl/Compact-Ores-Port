package doublenegation.mods.compactores.cachedb;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Result of comparing the live mod list against the saved database.
 * Produced once per launch by {@link OreDatabase#detectModChanges()}.
 */
public final class ModChangeSet {

    public boolean firstRun;

    public final List<String> added = new ArrayList<>();
    public final List<String> updated = new ArrayList<>();
    public final List<String> removed = new ArrayList<>();
    public final List<String> unchanged = new ArrayList<>();

    /** Human readable reason per mod id (why it was or was not rescanned). */
    public final Map<String, String> reasons = new LinkedHashMap<>();
    /** Current mod id -> version. */
    public final Map<String, String> versions = new TreeMap<>();
    /** Current mod id -> resolved JAR path (may be null). */
    public final Map<String, Path> jarPaths = new TreeMap<>();

    public long detectMs;
    public long scanMs;

    public boolean changed() {
        return !added.isEmpty() || !updated.isEmpty() || !removed.isEmpty();
    }

    public int addedCount() { return added.size(); }
    public int updatedCount() { return updated.size(); }
    public int removedCount() { return removed.size(); }
    public int unchangedCount() { return unchanged.size(); }

    public String describe() {
        if (!changed()) {
            return "no changes (" + unchanged.size() + " cached mods)";
        }
        return "+" + added.size() + " new, ~" + updated.size() + " updated, -"
                + removed.size() + " removed (" + unchanged.size() + " cached)";
    }
}
