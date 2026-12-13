package doublenegation.mods.compactores.compat.jei;

import net.minecraft.world.item.ItemStack;

/**
 * Immutable JEI recipe model for a single compact ore.
 * Input is the compact ore item itself, output is the base ore's item stack,
 * and the roll bounds describe how many times the base loot is rolled.
 */
public final class CompactOreJeiRecipe {

    private final ItemStack compactOreStack;
    private final ItemStack baseStack;
    private final String baseBlockId;
    private final int minRolls;
    private final int maxRolls;
    private final float spawnProbability;

    public CompactOreJeiRecipe(ItemStack compactOreStack, ItemStack baseStack,
                               String baseBlockId, int minRolls, int maxRolls, float spawnProbability) {
        this.compactOreStack = compactOreStack;
        this.baseStack = baseStack;
        this.baseBlockId = baseBlockId;
        this.minRolls = minRolls;
        this.maxRolls = maxRolls;
        this.spawnProbability = spawnProbability;
    }

    public ItemStack getCompactOreStack() {
        return compactOreStack;
    }

    public ItemStack getBaseStack() {
        return baseStack;
    }

    public String getBaseBlockId() {
        return baseBlockId;
    }

    public int getMinRolls() {
        return minRolls;
    }

    public int getMaxRolls() {
        return maxRolls;
    }

    public float getSpawnProbability() {
        return spawnProbability;
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof CompactOreJeiRecipe other)) return false;
        return baseBlockId.equals(other.baseBlockId)
                && ItemStack.matches(compactOreStack, other.compactOreStack)
                && ItemStack.matches(baseStack, other.baseStack);
    }

    @Override
    public int hashCode() {
        int result = baseBlockId.hashCode();
        result = 31 * result + compactOreStack.hashCode();
        result = 31 * result + baseStack.hashCode();
        return result;
    }
}
