package doublenegation.mods.compactores.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import doublenegation.mods.compactores.CompactOre;
import doublenegation.mods.compactores.CompactOreRegistry;
import doublenegation.mods.compactores.CompactOreResourceGen;
import doublenegation.mods.compactores.CompactOreState;
import doublenegation.mods.compactores.CompactOres;
import doublenegation.mods.compactores.CompactUi;
import doublenegation.mods.compactores.ModernButton;
import doublenegation.mods.compactores.OreConfigScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * In-game configuration screen for Compact Ores Port.
 *
 * Features:
 * - Section-organized settings with descriptive tooltips on hover
 * - Edit all global defaults: rolls, probability, textures, retrogen, etc.
 * - Late Generation and GetDrops mode as new global toggles
 * - Reset to Defaults button
 * - View loaded ore list with color-coded details
 * - Save & Apply: hot-reloads configs + regenerates textures
 *   NO game restart needed!
 */
@OnlyIn(Dist.CLIENT)
public class CompactOresConfigScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();
    // CRITICAL: Use Locale.US to always write '.' as decimal separator in TOML
    private static final DecimalFormat PROB_FMT = new DecimalFormat("0.0##", DecimalFormatSymbols.getInstance(Locale.US));

    // ── Default values (matching OreBuilder constants) ──────────────────
    private static final int     DEF_MIN_ROLLS    = 3;
    private static final int     DEF_MAX_ROLLS    = 5;
    private static final float   DEF_SPAWN_PROB   = 0.1f;
    private static final boolean DEF_GEN_TEX      = true;
    private static final boolean DEF_RETROGEN     = true;
    private static final int     DEF_COLOR_DIFF   = -3;
    private static final boolean DEF_LATE_GEN     = false;
    private static final boolean DEF_USE_GETDROPS = false;
    private static final int     DEF_FORTUNE_CAP  = 10;

    // ── Colors ─────────────────────────────────────────────────────────
    private static final int C_GOLD   = 0xFFAA00;
    private static final int C_AQUA   = 0x55FFFF;
    private static final int C_GRAY   = 0xAAAAAA;
    private static final int C_LGRAY  = 0xC0C0C0;
    private static final int C_GREEN  = 0x55FF55;
    private static final int C_RED    = 0xFF5555;
    private static final int C_WHITE  = 0xFFFFFF;
    private static final int C_YELLOW = 0xFFFF55;
    private static final int C_LINE   = 0x60FFFFFF;

    private final Screen parentScreen;

    // ── Editable values ────────────────────────────────────────────────
    private int     minRolls;
    private int     maxRolls;
    private float   spawnProbability;
    private boolean generateTextures;
    private boolean retrogen;
    private int     maxOreLayerColorDiff;
    private boolean lateGeneration;
    private boolean useGetDrops;
    private int     fortuneCap;

    // ── Widgets ────────────────────────────────────────────────────────
    private Button minRollsBtn, maxRollsBtn;
    private Button spawnProbBtn, retrogenBtn;
    private Button genTexBtn, colorDiffBtn;
    private Button lateGenBtn, useGetDropsBtn, fortuneCapBtn;
    private Button resetBtn, saveBtn;
    private OreListWidget oreList;
    private ModernButton oresTabBtn, settingsTabBtn;

    // ── Layout cache ───────────────────────────────────────────────────
    private int panelW, panelLeft, panelTop, panelH, listTop, listBottom, footerY;
    private int footerTop, footerHeight, footerButtonY, footerCenterY;
    private boolean compactLayout;
    private int secDropsY, secWorldY, secTexAdvY, secOresY;

    // ── State ──────────────────────────────────────────────────────────
    private boolean dirty = false;
    private String  statusMessage = "";
    private int     statusColor   = C_GRAY;
    private long    statusFadeTime = 0;
    // Pending tooltip from list entries — rendered outside scissor
    private List<Component> pendingListTooltip;
    private int pendingTipX, pendingTipY;

    public CompactOresConfigScreen(Screen parent) {
        super(Component.translatable("gui.compactores.config.title"));
        this.parentScreen = parent;
        resetValues();
        loadCurrentValues();
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  DEFAULTS & LOAD
     * ═══════════════════════════════════════════════════════════════════ */

    private void resetValues() {
        minRolls             = DEF_MIN_ROLLS;
        maxRolls             = DEF_MAX_ROLLS;
        spawnProbability     = DEF_SPAWN_PROB;
        generateTextures     = DEF_GEN_TEX;
        retrogen             = DEF_RETROGEN;
        maxOreLayerColorDiff = DEF_COLOR_DIFF;
        lateGeneration       = DEF_LATE_GEN;
        useGetDrops          = DEF_USE_GETDROPS;
        fortuneCap           = DEF_FORTUNE_CAP;
    }

    private void loadCurrentValues() {
        Path cfg = FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_global.toml");
        if (!Files.exists(cfg)) return;
        try (CommentedFileConfig fc = CommentedFileConfig.of(cfg)) {
            fc.load();
            minRolls             = cfgInt(fc,   "minRolls",             DEF_MIN_ROLLS);
            maxRolls             = cfgInt(fc,   "maxRolls",             DEF_MAX_ROLLS);
            spawnProbability     = cfgFloat(fc, "spawnProbability",     DEF_SPAWN_PROB);
            generateTextures     = cfgBool(fc,  "generateTexture",     DEF_GEN_TEX);
            retrogen             = cfgBool(fc,  "retrogen",            DEF_RETROGEN);
            maxOreLayerColorDiff = cfgInt(fc,   "maxOreLayerColorDiff", DEF_COLOR_DIFF);
            lateGeneration       = cfgBool(fc,  "lateGeneration",      DEF_LATE_GEN);
            useGetDrops          = cfgBool(fc,  "useGetDrops",         DEF_USE_GETDROPS);
            fortuneCap           = cfgInt(fc,   "maxFortuneLevel",       DEF_FORTUNE_CAP);
        } catch (Exception e) {
            LOGGER.warn("Could not read _global.toml", e);
        }
    }

    private int cfgInt(CommentedFileConfig c, String key, int def) {
        try {
            var sub = c.get("!global");
            if (sub instanceof com.electronwill.nightconfig.core.Config cfg) {
                var v = cfg.get(key);
                if (v instanceof Number n) return n.intValue();
            }
        } catch (Exception ignored) {}
        return def;
    }

    private float cfgFloat(CommentedFileConfig c, String key, float def) {
        try {
            var sub = c.get("!global");
            if (sub instanceof com.electronwill.nightconfig.core.Config cfg) {
                var v = cfg.get(key);
                if (v instanceof Number n) return n.floatValue();
            }
        } catch (Exception ignored) {}
        return def;
    }

    private boolean cfgBool(CommentedFileConfig c, String key, boolean def) {
        try {
            var sub = c.get("!global");
            if (sub instanceof com.electronwill.nightconfig.core.Config cfg) {
                var v = cfg.get(key);
                if (v instanceof Boolean b) return b;
            }
        } catch (Exception ignored) {}
        return def;
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  INIT — lays out all buttons with tooltips
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    protected void init() {
        int cx = this.width / 2;
        panelW = Math.min(660, this.width - 24);
        panelH = this.height - 20;
        compactLayout = this.height < 360;
        panelLeft = cx - panelW / 2;
        panelTop = 10;
        calculateFooter(panelTop, panelH);
        int contentLeft = panelLeft + 16;
        int contentW = panelW - 32;
        int half = (contentW - 6) / 2;
        int btnH = 20;
        int tabW = 88;
        int tabH = 18;
        int tabY = panelTop + 12;
        int settingsX = contentLeft + contentW - tabW;
        int oresX = settingsX - 4 - tabW;

        oresTabBtn = addRenderableWidget(new ModernButton(oresX, tabY, tabW, tabH,
                Component.translatable("gui.compactores.ui.ores"), b -> openOres(),
                ModernButton.Style.GHOST));
        settingsTabBtn = addRenderableWidget(new ModernButton(settingsX, tabY, tabW, tabH,
                Component.translatable("gui.compactores.ui.settings"), b -> {}, ModernButton.Style.GHOST)
                .selected(true));

        secDropsY = compactLayout ? 52 : 76;
        int y = compactLayout ? 64 : 90;
        minRollsBtn = addRenderableWidget(new ModernButton(contentLeft, y, half, btnH,
                fmtVal("gui.compactores.config.min_rolls", minRolls),
                b -> { minRolls = hasShiftDown() ? decClamp(minRolls, 1) : incClamp(minRolls, 10); markDirty(); },
                ModernButton.Style.SECONDARY));
        maxRollsBtn = addRenderableWidget(new ModernButton(contentLeft + half + 6, y, half, btnH,
                fmtVal("gui.compactores.config.max_rolls", maxRolls),
                b -> { maxRolls = hasShiftDown() ? decClamp(maxRolls, 1) : incClamp(maxRolls, 20); markDirty(); },
                ModernButton.Style.SECONDARY));

        fortuneCapBtn = addRenderableWidget(new ModernButton(contentLeft, compactLayout ? 86 : 112, contentW, btnH,
                fmtFortuneCap(),
                b -> { fortuneCap = hasShiftDown() ? cycleFortuneCapBack(fortuneCap) : cycleFortuneCap(fortuneCap); markDirty(); },
                ModernButton.Style.SECONDARY));

        secWorldY = compactLayout ? 120 : 154;
        y = compactLayout ? 132 : 166;
        spawnProbBtn = addRenderableWidget(new ModernButton(contentLeft, y, half, btnH, fmtProb(),
                b -> { spawnProbability = hasShiftDown() ? cycleProbBack(spawnProbability) : cycleProb(spawnProbability); markDirty(); },
                ModernButton.Style.SECONDARY));
        retrogenBtn = addRenderableWidget(new ModernButton(contentLeft + half + 6, y, half, btnH,
                fmtToggle("gui.compactores.config.retrogen", retrogen),
                b -> { retrogen = !retrogen; markDirty(); }, ModernButton.Style.SECONDARY));

        secTexAdvY = compactLayout ? 164 : 216;
        y = compactLayout ? 176 : 228;
        genTexBtn = addRenderableWidget(new ModernButton(contentLeft, y, half, btnH,
                fmtToggle("gui.compactores.config.gen_textures", generateTextures),
                b -> { generateTextures = !generateTextures; markDirty(); }, ModernButton.Style.SECONDARY));
        colorDiffBtn = addRenderableWidget(new ModernButton(contentLeft + half + 6, y, half, btnH,
                fmtColorDiff(),
                b -> { maxOreLayerColorDiff = hasShiftDown() ? cycleColorDiffBack(maxOreLayerColorDiff) : cycleColorDiff(maxOreLayerColorDiff); markDirty(); },
                ModernButton.Style.SECONDARY));

        y += btnH + 2;
        lateGenBtn = addRenderableWidget(new ModernButton(contentLeft, y, half, btnH,
                fmtToggle("gui.compactores.config.late_gen", lateGeneration),
                b -> { lateGeneration = !lateGeneration; markDirty(); }, ModernButton.Style.SECONDARY));
        // lateGeneration belongs to the legacy feature generator; this port
        // cannot honor it, so do not present it as an active toggle.
        lateGenBtn.active = false;
        useGetDropsBtn = addRenderableWidget(new ModernButton(contentLeft + half + 6, y, half, btnH,
                fmtToggle("gui.compactores.config.use_get_drops", useGetDrops),
                b -> { useGetDrops = !useGetDrops; markDirty(); }, ModernButton.Style.SECONDARY));

        // The loaded-ore list belongs to the Ores tab; keeping it here made
        // cards cramped and overflow on small GUI scales.
        oreList = null;

        footerY = footerButtonY;
        int thirdW = (contentW - 12) / 3;
        resetBtn = addRenderableWidget(new ModernButton(contentLeft, footerY, thirdW, btnH,
                Component.translatable("gui.compactores.config.reset"), b -> performReset(),
                ModernButton.Style.GHOST));
        saveBtn = addRenderableWidget(new ModernButton(contentLeft + thirdW + 6, footerY, thirdW, btnH,
                Component.translatable("gui.compactores.config.save_apply"), b -> saveAndApply(),
                ModernButton.Style.PRIMARY));
        addRenderableWidget(new ModernButton(contentLeft + 2 * (thirdW + 6), footerY, thirdW, btnH,
                CommonComponents.GUI_CANCEL, b -> onClose(), ModernButton.Style.SECONDARY));
    }
    /* ═══════════════════════════════════════════════════════════════════
     *  RENDER — title, sections, decorative lines, status
     * ═══════════════════════════════════════════════════════════════════ */

    private void calculateFooter(int top, int height) {
        footerHeight = 46;
        int panelBottom = top + height;
        footerTop = panelBottom - footerHeight;
        footerCenterY = footerTop + footerHeight / 2;
        footerButtonY = CompactUi.centeredInFooter(footerTop, footerHeight, 20);
    }
    @Override
    public void render(GuiGraphics gfx, int mx, int my, float pt) {
        int contentLeft = panelLeft + 16;
        int contentW = panelW - 32;

        // Menu: vanilla dirt. In-world: transparent like the other tabs.
        if (this.minecraft != null && this.minecraft.level == null) this.renderDirtBackground(gfx);
        CompactUi.backgroundSubtle(gfx, this.width, this.height);
        CompactUi.panel(gfx, panelLeft, panelTop, panelW, panelH);

        gfx.drawString(this.font, Component.literal("COMPACT ORES").withStyle(ChatFormatting.BOLD),
                contentLeft, panelTop + 12, CompactUi.ACCENT, false);
        gfx.drawString(this.font, Component.translatable("gui.compactores.config.title"),
                contentLeft, panelTop + 25, CompactUi.TEXT, false);

        long now = System.currentTimeMillis();
        if (!statusMessage.isEmpty() && now >= statusFadeTime) statusMessage = "";

        CompactUi.card(gfx, panelLeft + 12, secDropsY - 8, panelW - 24, 68);
        CompactUi.card(gfx, panelLeft + 12, secWorldY - 8, panelW - 24, 44);
        CompactUi.card(gfx, panelLeft + 12, secTexAdvY - 8, panelW - 24, 64);
        if (!compactLayout) {
            int summaryY = secTexAdvY + 76;
            if (summaryY + 58 < footerTop - 16) {
                CompactUi.card(gfx, contentLeft, summaryY, contentW, 58);
                gfx.drawString(this.font, Component.translatable("gui.compactores.settings.summary"),
                        contentLeft + 10, summaryY + 8, CompactUi.ACCENT, false);
                int total = CompactOreRegistry.getAllOres().size();
                int enabled = 0;
                for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                    if (!CompactOreState.isDisabled(ore.getBaseBlockId())) enabled++;
                }
                gfx.drawString(this.font, Component.translatable("gui.compactores.dash.ores").getString()
                                + ": " + enabled + " / " + total,
                        contentLeft + 12, summaryY + 24, CompactUi.TEXT_SOFT, false);
                gfx.drawString(this.font, Component.translatable("gui.compactores.config.fortune_cap", fortuneCap).getString(),
                        contentLeft + 12, summaryY + 38, CompactUi.WARNING, false);
            }
        }
        if (oreList != null) {
            CompactUi.card(gfx, panelLeft + 8, listTop - 4, panelW - 16,
                    Math.max(24, listBottom - listTop + 8));
        }

        drawSectionHeader(gfx, "gui.compactores.config.section.drops", secDropsY, CompactUi.ACCENT);
        drawSectionHeader(gfx, "gui.compactores.config.section.worldgen", secWorldY, CompactUi.ACCENT);
        drawSectionHeader(gfx, "gui.compactores.config.section.texadv", secTexAdvY, CompactUi.ACCENT);
        if (oreList != null) {
            int count = CompactOreRegistry.getAllOres().size();
            drawSectionFromComponent(gfx,
                    Component.translatable("gui.compactores.config.ore_header", count),
                    secOresY, CompactUi.TEXT_SOFT);
        }

        CompactUi.divider(gfx, contentLeft, footerTop, contentW, CompactUi.BORDER_SOFT);

        if (!statusMessage.isEmpty()) {
            long remaining = statusFadeTime - now;
            if (remaining > 0) {
                float ratio = Math.min(1f, remaining / 4000f);
                int alpha = (int) (ratio * 255) << 24;
                gfx.drawString(this.font, statusMessage, contentLeft, footerCenterY - this.font.lineHeight / 2,
                        alpha | (statusColor & 0xFFFFFF), false);
            }
        }

        if (dirty && statusMessage.isEmpty() && !compactLayout) {
            int chipW = this.font.width(Component.translatable("gui.compactores.config.unsaved")) + 12;
            CompactUi.roundedRect(gfx, contentLeft + 220, footerCenterY - 7, chipW, 14, 0x30FFD166);
            gfx.drawString(this.font, Component.translatable("gui.compactores.config.unsaved"),
                    contentLeft + 226, footerCenterY - 4, CompactUi.WARNING, false);
        }

        pendingListTooltip = null;
        super.render(gfx, mx, my, pt);

        renderButtonTooltip(gfx, minRollsBtn, "gui.compactores.config.tooltip.min_rolls", mx, my);
        renderButtonTooltip(gfx, maxRollsBtn, "gui.compactores.config.tooltip.max_rolls", mx, my);
        renderButtonTooltip(gfx, spawnProbBtn, "gui.compactores.config.tooltip.spawn_prob", mx, my);
        renderButtonTooltip(gfx, retrogenBtn, "gui.compactores.config.tooltip.retrogen", mx, my);
        renderButtonTooltip(gfx, genTexBtn, "gui.compactores.config.tooltip.gen_textures", mx, my);
        renderButtonTooltip(gfx, colorDiffBtn, "gui.compactores.config.tooltip.color_diff", mx, my);
        renderButtonTooltip(gfx, lateGenBtn, "gui.compactores.config.tooltip.late_gen", mx, my);
        renderButtonTooltip(gfx, useGetDropsBtn, "gui.compactores.config.tooltip.use_get_drops", mx, my);
        renderButtonTooltip(gfx, fortuneCapBtn, "gui.compactores.config.tooltip.fortune_cap", mx, my);
        renderButtonTooltip(gfx, resetBtn, "gui.compactores.config.tooltip.reset", mx, my);
        renderButtonTooltip(gfx, saveBtn, "gui.compactores.config.tooltip.save", mx, my);

        if (pendingListTooltip != null) {
            gfx.renderTooltip(font, pendingListTooltip, Optional.empty(), pendingTipX, pendingTipY);
        }
    }
    /** Render a multiline tooltip if the mouse is hovering over the given button */
    private void renderButtonTooltip(GuiGraphics gfx, Button btn, String langKey, int mx, int my) {
        if (btn != null && btn.isMouseOver(mx, my)) {
            String raw = Component.translatable(langKey).getString().replace("\\n", "\n");
            List<Component> lines = new java.util.ArrayList<>();
            for (String line : raw.split("\n")) {
                lines.add(Component.literal(line));
            }
            gfx.renderTooltip(font, lines, Optional.empty(), mx, my);
        }
    }

    /** Draw section header: ─── Label ─────── with thin lines on both sides */
    private void drawSectionHeader(GuiGraphics gfx, String langKey, int y, int color) {
        drawSectionFromComponent(gfx,
                Component.translatable(langKey).withStyle(ChatFormatting.AQUA), y, color);
    }

    private void drawSectionFromComponent(GuiGraphics gfx, Component text, int y, int color) {
        gfx.drawString(this.font, text, panelLeft + 20, y, color, false);
    }
    /* ═══════════════════════════════════════════════════════════════════
     *  RESET TO DEFAULTS
     * ═══════════════════════════════════════════════════════════════════ */

    private void openOres() {
        if (this.minecraft != null) this.minecraft.setScreen(new OreConfigScreen(this.parentScreen));
    }



    private void performReset() {
        resetValues();
        dirty = true;
        updateAllLabels();
        setStatus(Component.translatable("gui.compactores.config.reset_done").getString(), C_YELLOW);
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  SAVE & HOT-RELOAD
     * ═══════════════════════════════════════════════════════════════════ */

    private void saveAndApply() {
        // 1. Write _global.toml
        Path globalCfg = FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_global.toml");
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("# Compact Ores Port — Global Configuration\n");
            sb.append("# Edited in-game. Changes apply immediately!\n\n");
            sb.append("[\"!global\"]\n");
            sb.append("minRolls = ").append(minRolls).append('\n');
            sb.append("maxRolls = ").append(maxRolls).append('\n');
            sb.append("spawnProbability = ").append(PROB_FMT.format(spawnProbability)).append('\n');
            sb.append("generateTexture = ").append(generateTextures).append('\n');
            sb.append("retrogen = ").append(retrogen).append('\n');
            sb.append("maxOreLayerColorDiff = ").append(maxOreLayerColorDiff).append('\n');
            sb.append("lateGeneration = ").append(lateGeneration).append('\n');
            sb.append("useGetDrops = ").append(useGetDrops).append('\n');
            sb.append("maxFortuneLevel = ").append(fortuneCap).append('\n');

            Files.createDirectories(globalCfg.getParent());
            Files.writeString(globalCfg, sb.toString());
            LOGGER.info("Compact Ores Port: Saved _global.toml");
        } catch (Exception e) {
            LOGGER.error("Failed to save config", e);
            setStatus(Component.translatable("gui.compactores.config.save_error").getString(), C_RED);
            return;
        }

        // 2. Hot-reload
        try {
            List<CompactOre> newOres = ConfigLoader.loadOres();
            CompactOres.hotReload(newOres);
            CompactOreResourceGen.generateResourcePack(newOres);

            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.reloadResourcePacks().thenRun(() ->
                    mc.execute(() -> {
                        try { CompactOres.rebuildCreativeTab(); }
                        catch (Exception ignored) {}
                    })
                );
            }

            dirty = false;
            setStatus(Component.translatable("gui.compactores.config.saved").getString(), C_GREEN);
            LOGGER.info("Compact Ores Port: Hot-reload complete ({} ores)", newOres.size());

            if (oreList != null) oreList.refreshEntries();
        } catch (Exception e) {
            LOGGER.error("Hot-reload failed", e);
            setStatus(Component.translatable("gui.compactores.config.reload_error").getString()
                    + e.getMessage(), C_RED);
        }
    }

    private void setStatus(String msg, int color) {
        statusMessage  = msg;
        statusColor    = color;
        statusFadeTime = System.currentTimeMillis() + 5000;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(parentScreen);
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  LABEL FORMATTING — keeps button text in sync with values
     * ═══════════════════════════════════════════════════════════════════ */

    private void markDirty() {
        dirty = true;
        updateAllLabels();
    }

    private void updateAllLabels() {
        minRollsBtn   .setMessage(fmtVal("gui.compactores.config.min_rolls", minRolls));
        maxRollsBtn   .setMessage(fmtVal("gui.compactores.config.max_rolls", maxRolls));
        spawnProbBtn  .setMessage(fmtProb());
        retrogenBtn   .setMessage(fmtToggle("gui.compactores.config.retrogen",      retrogen));
        genTexBtn     .setMessage(fmtToggle("gui.compactores.config.gen_textures",   generateTextures));
        colorDiffBtn  .setMessage(fmtColorDiff());
        lateGenBtn    .setMessage(fmtToggle("gui.compactores.config.late_gen",       lateGeneration));
        useGetDropsBtn.setMessage(fmtToggle("gui.compactores.config.use_get_drops",  useGetDrops));
        fortuneCapBtn.setMessage(fmtFortuneCap());
    }

    /** Format numeric value button: "Label: 3" */
    private static Component fmtVal(String key, int val) {
        return Component.translatable(key, val);
    }

    /** Format probability as percentage: "Spawn Probability: 10%" */
    private Component fmtProb() {
        int pctInt = Math.round(spawnProbability * 100);
        float pctF = spawnProbability * 100f;
        String str = (pctF == pctInt) ? (pctInt + "%")
                                      : (String.format("%.1f%%", pctF));
        return Component.translatable("gui.compactores.config.spawn_prob", str);
    }

    /** Format toggle button: "Label: ON" / "Label: OFF" with green/red coloring */
    private static Component fmtToggle(String key, boolean on) {
        MutableComponent label = Component.translatable(key);
        Component state = on
                ? Component.translatable("gui.compactores.config.on").withStyle(ChatFormatting.GREEN)
                : Component.translatable("gui.compactores.config.off").withStyle(ChatFormatting.RED);
        return label.append(": ").append(state);
    }

    private Component fmtFortuneCap() {
        return Component.translatable("gui.compactores.config.fortune_cap", fortuneCap);
    }

    /** Format color diff button using localized detector names */
    private Component fmtColorDiff() {
        String modeName = switch (maxOreLayerColorDiff) {
            case -3 -> Component.translatable(
                    "gui.compactores.textureeditor.detector.shading_aware").getString();
            case -2 -> Component.translatable(
                    "gui.compactores.textureeditor.detector.auto_rgb_change_diff").getString();
            case -1 -> Component.translatable(
                    "gui.compactores.textureeditor.detector.exact_match").getString();
            default -> String.valueOf(maxOreLayerColorDiff);
        };
        return Component.translatable("gui.compactores.config.color_diff", modeName);
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  VALUE CYCLING — click cycles forward, shift+click cycles back
     * ═══════════════════════════════════════════════════════════════════ */

    private static int incClamp(int v, int max) { return Math.min(v + 1, max); }
    private static int decClamp(int v, int min) { return Math.max(v - 1, min); }

    private static final float[] PROB_STEPS =
            {0.01f, 0.02f, 0.05f, 0.1f, 0.15f, 0.2f, 0.25f, 0.3f, 0.4f, 0.5f, 0.75f, 1.0f};

    private static float cycleProb(float c) {
        for (float v : PROB_STEPS) if (c < v - 0.001f) return v;
        return PROB_STEPS[0];
    }

    private static float cycleProbBack(float c) {
        for (int i = PROB_STEPS.length - 1; i >= 0; i--)
            if (c > PROB_STEPS[i] + 0.001f) return PROB_STEPS[i];
        return PROB_STEPS[PROB_STEPS.length - 1];
    }

    private static final int[] FORTUNE_CAP_MODES = {5, 10, 15, 20, 30, 50, 100, 255};

    private static int cycleFortuneCap(int c) {
        for (int i = 0; i < FORTUNE_CAP_MODES.length; i++)
            if (FORTUNE_CAP_MODES[i] == c) return FORTUNE_CAP_MODES[(i + 1) % FORTUNE_CAP_MODES.length];
        return 10;
    }

    private static int cycleFortuneCapBack(int c) {
        for (int i = 0; i < FORTUNE_CAP_MODES.length; i++)
            if (FORTUNE_CAP_MODES[i] == c) return FORTUNE_CAP_MODES[(i - 1 + FORTUNE_CAP_MODES.length) % FORTUNE_CAP_MODES.length];
        return 10;
    }

    private static final int[] COLOR_DIFF_MODES = {-3, -2, -1, 30, 60, 90, 120};

    private static int cycleColorDiff(int c) {
        for (int i = 0; i < COLOR_DIFF_MODES.length; i++)
            if (COLOR_DIFF_MODES[i] == c)
                return COLOR_DIFF_MODES[(i + 1) % COLOR_DIFF_MODES.length];
        return -3;
    }

    private static int cycleColorDiffBack(int c) {
        for (int i = 0; i < COLOR_DIFF_MODES.length; i++)
            if (COLOR_DIFF_MODES[i] == c)
                return COLOR_DIFF_MODES[(i - 1 + COLOR_DIFF_MODES.length) % COLOR_DIFF_MODES.length];
        return -3;
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  ORE LIST — scrollable list with color-coded ore details
     * ═══════════════════════════════════════════════════════════════════ */

    @OnlyIn(Dist.CLIENT)
    private class OreListWidget extends ObjectSelectionList<OreListWidget.OreEntry> {
        private final int centerX;

        public OreListWidget(Minecraft mc, int w, int top, int bot, int itemH, int cx) {
            super(mc, w, bot, top, bot, itemH);
            this.centerX = cx;
            this.setRenderBackground(false);
            this.setRenderTopAndBottom(false);
            refreshEntries();
        }

        void refreshEntries() {
            this.clearEntries();
            for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                this.addEntry(new OreEntry(ore));
            }
        }

        public int getTop() { return this.y0; }

        @Override
        public void render(GuiGraphics gfx, int mx, int my, float pt) {
            super.render(gfx, mx, my, pt);
            if (this.children().isEmpty()) {
                int cx = CompactOresConfigScreen.this.width / 2;
                gfx.drawCenteredString(font,
                        Component.translatable("gui.compactores.ui.empty"),
                        cx, this.y0 + 44, CompactUi.TEXT_SOFT);
                gfx.drawCenteredString(font,
                        Component.translatable("gui.compactores.ui.empty_hint"),
                        cx, this.y0 + 60, CompactUi.MUTED);
            }
        }

        @Override
        public int getRowWidth() { return Math.min(620, this.width - 24); }

        @Override
        protected int getScrollbarPosition() { return centerX + getRowWidth() / 2 + 6; }
        @OnlyIn(Dist.CLIENT)
        private class OreEntry extends ObjectSelectionList.Entry<OreEntry> {
            private final CompactOre ore;
            private final ItemStack icon;
            private final Component name;

            OreEntry(CompactOre ore) {
                this.ore = ore;
                Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ore.getBaseBlockId()));
                this.icon = block == null ? ItemStack.EMPTY : new ItemStack(block);
                this.name = block == null
                        ? Component.literal(CompactUi.shortId(ore.getBaseBlockId()))
                        : block.getName();
            }

            @Override
            public void render(GuiGraphics gfx, int idx, int top, int left,
                               int width, int height, int mx, int my, boolean hov, float pt) {
                CompactUi.roundedRect(gfx, left, top + 1, width, height - 2,
                        hov ? CompactUi.CARD_HOVER : (idx % 2 == 0 ? CompactUi.CARD : CompactUi.PANEL_SOFT));
                CompactUi.border(gfx, left, top + 1, width, height - 2,
                        hov ? CompactUi.BORDER : CompactUi.BORDER_SOFT);
                gfx.fill(left + 1, top + 4, left + 3, top + height - 4, CompactUi.TEAL);
                CompactUi.renderCenteredItem(gfx, icon, left + 8, top, height);

                int textX = left + 28;
                gfx.drawString(font, name, textX, top + 3, CompactUi.TEXT, false);
                String stats = CompactUi.shortId(ore.getBaseBlockId())
                        + "   \u00d7" + ore.getMinRolls() + "\u2013" + ore.getMaxRolls()
                        + "   " + Math.round(ore.getSpawnProbability() * 100) + "%";
                gfx.drawString(font, stats, textX, top + 12, CompactUi.MUTED, false);

                if (hov && mx >= left && mx <= left + width && my >= top && my <= top + height) {
                    java.util.List<Component> tips = new java.util.ArrayList<>();
                    tips.add(Component.literal(ore.getBaseBlockId())
                            .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                    tips.add(Component.empty());
                    tips.add(Component.translatable("item.compactores.tooltip.drops",
                            ore.getMinRolls(), ore.getMaxRolls()).withStyle(ChatFormatting.GOLD));
                    int pct = Math.round(ore.getSpawnProbability() * 100);
                    tips.add(Component.translatable("item.compactores.tooltip.spawn_chance",
                            pct + "%").withStyle(ChatFormatting.GREEN));
                    tips.add(Component.translatable("gui.compactores.config.tooltip.ore_retrogen",
                            ore.isRetrogen()
                                    ? Component.translatable("gui.compactores.config.on").getString()
                                    : Component.translatable("gui.compactores.config.off").getString())
                            .withStyle(ChatFormatting.AQUA));
                    tips.add(Component.translatable("gui.compactores.config.tooltip.ore_gen_tex",
                            ore.isGenerateTexture()
                                    ? Component.translatable("gui.compactores.config.on").getString()
                                    : Component.translatable("gui.compactores.config.off").getString())
                            .withStyle(ChatFormatting.AQUA));
                    CompactOresConfigScreen.this.pendingListTooltip = tips;
                    CompactOresConfigScreen.this.pendingTipX = mx;
                    CompactOresConfigScreen.this.pendingTipY = my;
                }
            }

            @Override
            public Component getNarration() {
                return Component.literal(ore.getBaseBlockId());
            }
        }    }
}
