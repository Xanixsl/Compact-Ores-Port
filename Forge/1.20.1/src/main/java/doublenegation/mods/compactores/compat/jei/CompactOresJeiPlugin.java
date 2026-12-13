package doublenegation.mods.compactores.compat.jei;

import doublenegation.mods.compactores.CompactOre;
import doublenegation.mods.compactores.CompactOreBlock;
import doublenegation.mods.compactores.CompactOres;
import doublenegation.mods.compactores.CompactOreRegistry;
import doublenegation.mods.compactores.CompactOreState;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Real JEI plugin for Compact Ores.
 * <p>
 * Recipes are derived from the live {@link CompactOreRegistry}, using actual compact
 * ore item stacks, actual base ore item stacks and the configured roll bounds.
 * Suppressed/disabled ores and ores without a registered block are skipped.
 */
@JeiPlugin
public final class CompactOresJeiPlugin implements IModPlugin {

    private static final ResourceLocation UID =
            new ResourceLocation("compactores", "jei_plugin");
    private static IJeiRuntime runtime;

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        CompactOres.addRuntimeViewListener(CompactOresJeiPlugin::refreshRuntime);
        refreshRuntime();
    }

    @Override
    public void onRuntimeUnavailable() {
        CompactOres.removeRuntimeViewListener(CompactOresJeiPlugin::refreshRuntime);
        runtime = null;
    }

    private static void refreshRuntime() {
        if (runtime == null) return;
        List<CompactOreJeiRecipe> all = buildRecipes();
        List<CompactOreJeiRecipe> disabled = new ArrayList<>();
        List<CompactOreJeiRecipe> enabled = new ArrayList<>();
        for (CompactOreJeiRecipe recipe : all) {
            if (CompactOreState.isDisabled(recipe.getBaseBlockId())) disabled.add(recipe);
            else enabled.add(recipe);
        }
        var manager = runtime.getRecipeManager();
        if (!disabled.isEmpty()) manager.hideRecipes(CompactOreJeiCategory.RECIPE_TYPE, disabled);
        if (!enabled.isEmpty()) manager.unhideRecipes(CompactOreJeiCategory.RECIPE_TYPE, enabled);
    }

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IDrawable icon = null;
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            if (ore == null) {
                continue;
            }
            Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (block == null) {
                continue;
            }
            Item item = CompactOreRegistry.getItemInstance(ore.getResourceName());
            ItemStack iconStack = item != null ? new ItemStack(item) : new ItemStack(block);
            if (iconStack.isEmpty()) {
                continue;
            }
            icon = registration.getJeiHelpers().getGuiHelper()
                    .createDrawableItemStack(iconStack);
            break;
        }
        if (icon == null) {
            icon = registration.getJeiHelpers().getGuiHelper()
                    .createDrawableItemStack(new ItemStack(Items.STONE));
        }
        registration.addRecipeCategories(new CompactOreJeiCategory(icon));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(CompactOreJeiCategory.RECIPE_TYPE, buildRecipes());
    }

    private static List<CompactOreJeiRecipe> buildRecipes() {
        List<CompactOreJeiRecipe> recipes = new ArrayList<>();

        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            if (ore == null) {
                continue;
            }
            Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (block == null) {
                continue;
            }

            Item item = CompactOreRegistry.getItemInstance(ore.getResourceName());
            ItemStack compactStack = item != null ? new ItemStack(item) : new ItemStack(block);
            if (compactStack.isEmpty()) {
                continue;
            }

            Block base = resolveBaseBlock(block, ore);
            if (base == null || base == block || base.asItem() == Items.AIR) {
                continue;
            }

            ItemStack baseStack = new ItemStack(base.asItem());
            if (baseStack.isEmpty()) {
                continue;
            }

            recipes.add(new CompactOreJeiRecipe(compactStack, baseStack, ore.getBaseBlockId(),
                    ore.getMinRolls(), ore.getMaxRolls(), ore.getSpawnProbability()));
        }

        return recipes;
    }

    private static Block resolveBaseBlock(Block compactBlock, CompactOre ore) {
        if (compactBlock instanceof CompactOreBlock compact) {
            Block base = compact.getBaseBlock();
            if (base != null) {
                return base;
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(ore.getBaseBlockId());
        return id != null ? ForgeRegistries.BLOCKS.getValue(id) : null;
    }
}
