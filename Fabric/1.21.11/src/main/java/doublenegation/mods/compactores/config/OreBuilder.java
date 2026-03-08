package doublenegation.mods.compactores.config;

import doublenegation.mods.compactores.CompactOre;

/**
 * Builder pattern for constructing CompactOre instances.
 * Supports 3 priority levels: per-ore > local (per-file) > global defaults.
 */
public class OreBuilder {

    public static final boolean G_GENERATE_TEXTURE = true;
    public static final int G_MAX_ORE_LAYER_COLOR_DIFF = -3;
    public static final boolean G_RETROGEN = true;
    public static final int G_MIN_ROLLS = 3;
    public static final int G_MAX_ROLLS = 5;
    public static final float G_SPAWN_PROBABILITY = 0.1f;
    public static final boolean G_USE_GET_DROPS = false;
    public static final boolean G_LATE_GENERATION = false;

    private final String baseBlockId;

    private Integer minRolls;
    private Integer maxRolls;
    private Float spawnProbability;
    private String oreTexture;
    private String rockTexture;
    private Boolean generateTexture;
    private Integer maxOreLayerColorDiff;
    private Boolean retrogen;
    private Boolean useGetDrops;
    private Boolean lateGeneration;

    private Integer localMinRolls;
    private Integer localMaxRolls;
    private Float localSpawnProbability;
    private String localOreTexture;
    private String localRockTexture;
    private Boolean localGenerateTexture;
    private Integer localMaxOreLayerColorDiff;
    private Boolean localRetrogen;
    private Boolean localUseGetDrops;
    private Boolean localLateGeneration;

    private Integer globalMinRolls;
    private Integer globalMaxRolls;
    private Float globalSpawnProbability;
    private Boolean globalGenerateTexture;
    private Integer globalMaxOreLayerColorDiff;
    private Boolean globalRetrogen;
    private Boolean globalUseGetDrops;
    private Boolean globalLateGeneration;

    public OreBuilder(String baseBlockId) {
        this.baseBlockId = baseBlockId;
    }

    public OreBuilder minRolls(Integer v)             { this.minRolls = v; return this; }
    public OreBuilder maxRolls(Integer v)             { this.maxRolls = v; return this; }
    public OreBuilder spawnProbability(Float v)        { this.spawnProbability = v; return this; }
    public OreBuilder oreTexture(String v)            { this.oreTexture = v; return this; }
    public OreBuilder rockTexture(String v)           { this.rockTexture = v; return this; }
    public OreBuilder generateTexture(Boolean v)      { this.generateTexture = v; return this; }
    public OreBuilder maxOreLayerColorDiff(Integer v) { this.maxOreLayerColorDiff = v; return this; }
    public OreBuilder retrogen(Boolean v)             { this.retrogen = v; return this; }
    public OreBuilder useGetDrops(Boolean v)          { this.useGetDrops = v; return this; }
    public OreBuilder lateGeneration(Boolean v)       { this.lateGeneration = v; return this; }

    public OreBuilder localMinRolls(Integer v)             { this.localMinRolls = v; return this; }
    public OreBuilder localMaxRolls(Integer v)             { this.localMaxRolls = v; return this; }
    public OreBuilder localSpawnProbability(Float v)        { this.localSpawnProbability = v; return this; }
    public OreBuilder localOreTexture(String v)            { this.localOreTexture = v; return this; }
    public OreBuilder localRockTexture(String v)           { this.localRockTexture = v; return this; }
    public OreBuilder localGenerateTexture(Boolean v)      { this.localGenerateTexture = v; return this; }
    public OreBuilder localMaxOreLayerColorDiff(Integer v) { this.localMaxOreLayerColorDiff = v; return this; }
    public OreBuilder localRetrogen(Boolean v)             { this.localRetrogen = v; return this; }
    public OreBuilder localUseGetDrops(Boolean v)          { this.localUseGetDrops = v; return this; }
    public OreBuilder localLateGeneration(Boolean v)       { this.localLateGeneration = v; return this; }

    public OreBuilder globalMinRolls(Integer v)             { this.globalMinRolls = v; return this; }
    public OreBuilder globalMaxRolls(Integer v)             { this.globalMaxRolls = v; return this; }
    public OreBuilder globalSpawnProbability(Float v)        { this.globalSpawnProbability = v; return this; }
    public OreBuilder globalGenerateTexture(Boolean v)      { this.globalGenerateTexture = v; return this; }
    public OreBuilder globalMaxOreLayerColorDiff(Integer v) { this.globalMaxOreLayerColorDiff = v; return this; }
    public OreBuilder globalRetrogen(Boolean v)             { this.globalRetrogen = v; return this; }
    public OreBuilder globalUseGetDrops(Boolean v)          { this.globalUseGetDrops = v; return this; }
    public OreBuilder globalLateGeneration(Boolean v)       { this.globalLateGeneration = v; return this; }

    public CompactOre build() {
        String resourceName = "compactore__" + baseBlockId.replace(":", "__");

        int finalMinRolls = resolve(minRolls, localMinRolls, globalMinRolls, G_MIN_ROLLS);
        int finalMaxRolls = resolve(maxRolls, localMaxRolls, globalMaxRolls, G_MAX_ROLLS);
        float finalSpawnProb = resolve(spawnProbability, localSpawnProbability, globalSpawnProbability, G_SPAWN_PROBABILITY);
        boolean finalGenTexture = resolve(generateTexture, localGenerateTexture, globalGenerateTexture, G_GENERATE_TEXTURE);
        int finalColorDiff = resolve(maxOreLayerColorDiff, localMaxOreLayerColorDiff, globalMaxOreLayerColorDiff, G_MAX_ORE_LAYER_COLOR_DIFF);
        boolean finalRetrogen = resolve(retrogen, localRetrogen, globalRetrogen, G_RETROGEN);
        boolean finalUseGetDrops = resolve(useGetDrops, localUseGetDrops, globalUseGetDrops, G_USE_GET_DROPS);
        boolean finalLateGeneration = resolve(lateGeneration, localLateGeneration, globalLateGeneration, G_LATE_GENERATION);

        String finalOreTexture = oreTexture != null ? oreTexture : localOreTexture;
        String finalRockTexture = rockTexture != null ? rockTexture : localRockTexture;

        return new CompactOre(baseBlockId, resourceName, finalMinRolls, finalMaxRolls,
                finalSpawnProb, finalOreTexture, finalRockTexture,
                finalGenTexture, finalColorDiff, finalRetrogen,
                finalUseGetDrops, finalLateGeneration);
    }

    @SuppressWarnings("unchecked")
    private static <T> T resolve(T perOre, T local, T global, T defaultVal) {
        if (perOre != null) return perOre;
        if (local != null) return local;
        if (global != null) return global;
        return defaultVal;
    }
}
