package doublenegation.mods.compactores.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * JEI category that renders a compact ore item next to the base ore it is built from,
 * and draws the real roll bounds / spawn probability taken from {@code CompactOre}.
 * <p>
 * This is a real, data-backed category: every recipe is created from the live
 * {@code CompactOreRegistry} contents, so disabled or unregistered ores never appear.
 */
public final class CompactOreJeiCategory implements IRecipeCategory<CompactOreJeiRecipe> {

    public static final RecipeType<CompactOreJeiRecipe> RECIPE_TYPE =
            new RecipeType<>(new ResourceLocation("compactores", "compact_ore_drops"),
                    CompactOreJeiRecipe.class);

    private static final int WIDTH = 118;
    private static final int HEIGHT = 46;
    private static final int INPUT_X = 2;
    private static final int INPUT_Y = 2;
    private static final int OUTPUT_X = 84;
    private static final int OUTPUT_Y = 2;
    private static final int TEXT_COLOR = 0xFF404040;

    private final IDrawable icon;

    public CompactOreJeiCategory(IDrawable icon) {
        this.icon = icon;
    }

    @Override
    public RecipeType<CompactOreJeiRecipe> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.literal("Compact Ore Drops");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, CompactOreJeiRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                .setStandardSlotBackground()
                .addItemStack(recipe.getCompactOreStack());

        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, OUTPUT_Y)
                .setOutputSlotBackground()
                .addItemStack(recipe.getBaseStack());
    }

    @Override
    public void draw(CompactOreJeiRecipe recipe, IRecipeSlotsView recipeSlotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;

        Component rolls = Component.translatable(
                "item.compactores.tooltip.drops", recipe.getMinRolls(), recipe.getMaxRolls());
        guiGraphics.drawString(font, rolls, 2, 26, TEXT_COLOR, false);

        int percent = Math.round(recipe.getSpawnProbability() * 100.0F);
        Component chance = Component.translatable(
                "item.compactores.tooltip.spawn_chance", percent + "%");
        guiGraphics.drawString(font, chance, 2, 36, TEXT_COLOR, false);
    }
}
