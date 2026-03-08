package doublenegation.mods.compactores;

/**
 * Holds all data about a single compact ore type.
 * Immutable after construction.
 */
public class CompactOre implements Comparable<CompactOre> {

    private final String baseBlockId;       // e.g. "minecraft:coal_ore"
    private final String resourceName;      // e.g. "compactore__minecraft__coal_ore"
    private final int minRolls;
    private final int maxRolls;
    private final float spawnProbability;
    private final String oreTexture;        // e.g. "minecraft:block/coal_ore"
    private final String rockTexture;       // e.g. "minecraft:block/stone"
    private final boolean generateTexture;
    private final int maxOreLayerColorDiff;
    private final boolean retrogen;
    private final boolean useGetDrops;
    private final boolean lateGeneration;

    public CompactOre(String baseBlockId, String resourceName, int minRolls, int maxRolls,
                      float spawnProbability, String oreTexture, String rockTexture,
                      boolean generateTexture, int maxOreLayerColorDiff, boolean retrogen,
                      boolean useGetDrops, boolean lateGeneration) {
        this.baseBlockId = baseBlockId;
        this.resourceName = resourceName;
        this.minRolls = minRolls;
        this.maxRolls = maxRolls;
        this.spawnProbability = spawnProbability;
        this.oreTexture = oreTexture;
        this.rockTexture = rockTexture;
        this.generateTexture = generateTexture;
        this.maxOreLayerColorDiff = maxOreLayerColorDiff;
        this.retrogen = retrogen;
        this.useGetDrops = useGetDrops;
        this.lateGeneration = lateGeneration;
    }

    public String getBaseBlockId()       { return baseBlockId; }
    public String getResourceName()      { return resourceName; }
    public int getMinRolls()             { return minRolls; }
    public int getMaxRolls()             { return maxRolls; }
    public float getSpawnProbability()   { return spawnProbability; }
    public String getOreTexture()        { return oreTexture; }
    public String getRockTexture()       { return rockTexture; }
    public boolean isGenerateTexture()   { return generateTexture; }
    public int getMaxOreLayerColorDiff() { return maxOreLayerColorDiff; }
    public boolean isRetrogen()          { return retrogen; }
    public boolean isUseGetDrops()       { return useGetDrops; }
    public boolean isLateGeneration()    { return lateGeneration; }

    @Override
    public int compareTo(CompactOre o) {
        return this.baseBlockId.compareTo(o.baseBlockId);
    }

    @Override
    public String toString() {
        return "CompactOre{" + baseBlockId + ", rolls=" + minRolls + "-" + maxRolls +
               ", prob=" + spawnProbability + "}";
    }
}
