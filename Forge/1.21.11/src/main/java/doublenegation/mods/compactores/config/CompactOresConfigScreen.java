package doublenegation.mods.compactores.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.mojang.blaze3d.platform.InputConstants;
import doublenegation.mods.compactores.CompactOre;
import doublenegation.mods.compactores.CompactOreRegistry;
import doublenegation.mods.compactores.CompactOreResourceGen;
import doublenegation.mods.compactores.CompactOres;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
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

    // ── Colors ─────────────────────────────────────────────────────────
    private static final int C_GOLD   = 0xFFFFAA00;
    private static final int C_AQUA   = 0xFF55FFFF;
    private static final int C_GRAY   = 0xFFAAAAAA;
    private static final int C_LGRAY  = 0xFFC0C0C0;
    private static final int C_GREEN  = 0xFF55FF55;
    private static final int C_RED    = 0xFFFF5555;
    private static final int C_WHITE  = 0xFFFFFFFF;
    private static final int C_YELLOW = 0xFFFFFF55;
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

    // ── Widgets ────────────────────────────────────────────────────────
    private Button minRollsBtn, maxRollsBtn;
    private Button spawnProbBtn, retrogenBtn;
    private Button genTexBtn, colorDiffBtn;
    private Button lateGenBtn, useGetDropsBtn;
    private Button resetBtn, saveBtn;
    private OreListWidget oreList;

    // ── Layout cache ───────────────────────────────────────────────────
    private int panelW, panelLeft;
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
        panelW    = Math.min(380, this.width - 20);
        panelLeft = cx - panelW / 2;
        int half  = (panelW - 6) / 2;
        int btnH  = 20;
        int y;

        // ── Section: Drop Settings ─────────────────────────────────────
        secDropsY = 34;
        y = secDropsY + 12;

        minRollsBtn = addRenderableWidget(Button.builder(
                fmtVal("gui.compactores.config.min_rolls", minRolls),
                b -> { minRolls = hasShiftDown() ? decClamp(minRolls, 1)
                                                 : incClamp(minRolls, 10); markDirty(); }
        ).bounds(panelLeft, y, half, btnH).build());

        maxRollsBtn = addRenderableWidget(Button.builder(
                fmtVal("gui.compactores.config.max_rolls", maxRolls),
                b -> { maxRolls = hasShiftDown() ? decClamp(maxRolls, 1)
                                                 : incClamp(maxRolls, 20); markDirty(); }
        ).bounds(panelLeft + half + 6, y, half, btnH).build());

        // ── Section: World Generation ──────────────────────────────────
        secWorldY = y + btnH + 6;
        y = secWorldY + 12;

        spawnProbBtn = addRenderableWidget(Button.builder(fmtProb(),
                b -> { spawnProbability = hasShiftDown() ? cycleProbBack(spawnProbability)
                                                        : cycleProb(spawnProbability); markDirty(); }
        ).bounds(panelLeft, y, half, btnH).build());

        retrogenBtn = addRenderableWidget(Button.builder(
                fmtToggle("gui.compactores.config.retrogen", retrogen),
                b -> { retrogen = !retrogen; markDirty(); }
        ).bounds(panelLeft + half + 6, y, half, btnH).build());

        // ── Section: Textures & Advanced ───────────────────────────────
        secTexAdvY = y + btnH + 6;
        y = secTexAdvY + 12;

        genTexBtn = addRenderableWidget(Button.builder(
                fmtToggle("gui.compactores.config.gen_textures", generateTextures),
                b -> { generateTextures = !generateTextures; markDirty(); }
        ).bounds(panelLeft, y, half, btnH).build());

        colorDiffBtn = addRenderableWidget(Button.builder(fmtColorDiff(),
                b -> { maxOreLayerColorDiff = hasShiftDown()
                        ? cycleColorDiffBack(maxOreLayerColorDiff)
                        : cycleColorDiff(maxOreLayerColorDiff); markDirty(); }
        ).bounds(panelLeft + half + 6, y, half, btnH).build());

        y += btnH + 2;

        lateGenBtn = addRenderableWidget(Button.builder(
                fmtToggle("gui.compactores.config.late_gen", lateGeneration),
                b -> { lateGeneration = !lateGeneration; markDirty(); }
        ).bounds(panelLeft, y, half, btnH).build());

        useGetDropsBtn = addRenderableWidget(Button.builder(
                fmtToggle("gui.compactores.config.use_get_drops", useGetDrops),
                b -> { useGetDrops = !useGetDrops; markDirty(); }
        ).bounds(panelLeft + half + 6, y, half, btnH).build());

        // ── Ore List ───────────────────────────────────────────────────
        y += btnH + 8;
        secOresY = y;
        int listTop = secOresY + 16;
        int listBot = this.height - 42;
        if (listBot > listTop + 16) {
            oreList = new OreListWidget(this.minecraft, this.width, listTop, listBot, 16, cx);
            addRenderableWidget(oreList);
        }

        // ── Bottom: Reset | Save & Apply | Cancel ─────────────────────
        int botY   = this.height - 32;
        int thirdW = (panelW - 12) / 3;

        resetBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.config.reset"),
                b -> performReset()
        ).bounds(panelLeft, botY, thirdW, btnH).build());

        saveBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.config.save_apply")
                        .withStyle(ChatFormatting.GREEN),
                b -> saveAndApply()
        ).bounds(panelLeft + thirdW + 6, botY, thirdW, btnH).build());

        addRenderableWidget(Button.builder(
                CommonComponents.GUI_CANCEL,
                b -> onClose()
        ).bounds(panelLeft + 2 * (thirdW + 6), botY, thirdW, btnH).build());
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  RENDER — title, sections, decorative lines, status
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    public void renderBackground(GuiGraphics gfx, int mx, int my, float pt) {
        // suppress default 1.21.1 blur — we draw our own dark overlay in render()
    }

    @Override
    public void render(GuiGraphics gfx, int mx, int my, float pt) {
        gfx.fill(0, 0, this.width, this.height, 0xC0101010);
        int cx = this.width / 2;

        gfx.fill(0, 0, this.width, 32, 0xC0080808);
        gfx.fill(0, 32, this.width, 33, 0x60FFAA00);
        gfx.fill(0, 33, this.width, 34, 0x20FFAA00);

        gfx.drawCenteredString(this.font,
                Component.translatable("gui.compactores.config.title")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                cx, 4, C_GOLD);

        // Subtitle + hint on same line
        Component subtitle = Component.translatable("gui.compactores.config.subtitle");
        Component hint = Component.translatable("gui.compactores.config.shift_hint");
        gfx.drawCenteredString(this.font, subtitle, cx, 16, C_GRAY);
        gfx.drawString(this.font, hint.copy().withStyle(ChatFormatting.DARK_GRAY),
                panelLeft + panelW - font.width(hint), 24, 0xFF555555);

        drawSectionHeader(gfx, "gui.compactores.config.section.drops",    secDropsY,  C_AQUA);
        drawSectionHeader(gfx, "gui.compactores.config.section.worldgen", secWorldY,  C_AQUA);
        drawSectionHeader(gfx, "gui.compactores.config.section.texadv",   secTexAdvY, C_AQUA);

        if (oreList != null) {
            int count = CompactOreRegistry.getAllOres().size();
            drawSectionFromComponent(gfx,
                    Component.translatable("gui.compactores.config.ore_header", count)
                            .withStyle(ChatFormatting.YELLOW),
                    secOresY, C_YELLOW);
        }

        gfx.fill(0, this.height - 42, this.width, this.height, 0xC0080808);
        gfx.fill(0, this.height - 43, this.width, this.height - 42, 0x20FFAA00);
        gfx.fill(0, this.height - 42, this.width, this.height - 41, 0x60FFAA00);

        if (!statusMessage.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now < statusFadeTime) {
                float ratio = Math.min(1f, (statusFadeTime - now) / 4000f);
                int alpha = (int) (ratio * 255) << 24;
                gfx.drawCenteredString(this.font, statusMessage, cx,
                        this.height - 8, alpha | (statusColor & 0xFFFFFF));
            } else {
                statusMessage = "";
            }
        }

        if (dirty) {
            gfx.drawString(this.font,
                    Component.translatable("gui.compactores.config.unsaved")
                            .withStyle(ChatFormatting.YELLOW),
                    4, this.height - 10, C_YELLOW);
        }

        pendingListTooltip = null;
        super.render(gfx, mx, my, pt);

        // Render list tooltip outside scissor context
        if (pendingListTooltip != null) {
            gfx.setComponentTooltipForNextFrame(font, pendingListTooltip, pendingTipX, pendingTipY);
        }

        // ── Manual button tooltips ──
        renderButtonTooltip(gfx, minRollsBtn,    "gui.compactores.config.tooltip.min_rolls",    mx, my);
        renderButtonTooltip(gfx, maxRollsBtn,    "gui.compactores.config.tooltip.max_rolls",    mx, my);
        renderButtonTooltip(gfx, spawnProbBtn,   "gui.compactores.config.tooltip.spawn_prob",   mx, my);
        renderButtonTooltip(gfx, retrogenBtn,    "gui.compactores.config.tooltip.retrogen",     mx, my);
        renderButtonTooltip(gfx, genTexBtn,      "gui.compactores.config.tooltip.gen_textures", mx, my);
        renderButtonTooltip(gfx, colorDiffBtn,   "gui.compactores.config.tooltip.color_diff",   mx, my);
        renderButtonTooltip(gfx, lateGenBtn,     "gui.compactores.config.tooltip.late_gen",     mx, my);
        renderButtonTooltip(gfx, useGetDropsBtn, "gui.compactores.config.tooltip.use_get_drops",mx, my);
        renderButtonTooltip(gfx, resetBtn,       "gui.compactores.config.tooltip.reset",        mx, my);
        renderButtonTooltip(gfx, saveBtn,        "gui.compactores.config.tooltip.save",         mx, my);
    }

    /** Render a multiline tooltip if the mouse is hovering over the given button */
    private void renderButtonTooltip(GuiGraphics gfx, Button btn, String langKey, int mx, int my) {
        if (btn != null && btn.isMouseOver(mx, my)) {
            String raw = Component.translatable(langKey).getString();
            List<Component> lines = new java.util.ArrayList<>();
            for (String line : raw.split("\n")) {
                lines.add(Component.literal(line));
            }
            gfx.setComponentTooltipForNextFrame(font, lines, mx, my);
        }
    }

    /** Draw section header: ─── Label ─────── with thin lines on both sides */
    private void drawSectionHeader(GuiGraphics gfx, String langKey, int y, int color) {
        drawSectionFromComponent(gfx,
                Component.translatable(langKey).withStyle(ChatFormatting.AQUA), y, color);
    }

    private void drawSectionFromComponent(GuiGraphics gfx, Component text, int y, int color) {
        int cx   = this.width / 2;
        int tw   = this.font.width(text);
        int lineY = y + 4;
        gfx.fill(panelLeft, lineY, cx - tw / 2 - 5, lineY + 1, C_LINE);
        gfx.fill(cx + tw / 2 + 5, lineY, panelLeft + panelW, lineY + 1, C_LINE);
        gfx.drawCenteredString(this.font, text, cx, y, color);
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  RESET TO DEFAULTS
     * ═══════════════════════════════════════════════════════════════════ */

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

    private static boolean hasShiftDown() {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), InputConstants.KEY_LSHIFT)
            || InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), InputConstants.KEY_RSHIFT);
    }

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
            super(mc, w, bot - top, top, itemH);
            this.centerX = cx;
            refreshEntries();
        }

        void refreshEntries() {
            this.clearEntries();
            for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                this.addEntry(new OreEntry(ore));
            }
        }

        public int getTop() { return this.getY(); }

        @Override
        protected void renderListBackground(GuiGraphics gfx) {
            // No background — transparent
        }

        @Override
        protected void renderListSeparators(GuiGraphics gfx) {
            int w = CompactOresConfigScreen.this.width;
            int top = this.getY();
            int bottom = this.getBottom();
            // Gradient fade at top edge (12px)
            for (int i = 0; i < 12; i++) {
                int a = (int)(200 * (1.0f - (float)i / 12));
                gfx.fill(0, top + i, w, top + i + 1, (a << 24) | 0x101010);
            }
            // Gradient fade at bottom edge (12px)
            for (int i = 0; i < 12; i++) {
                int a = (int)(200 * ((float)(i + 1) / 12));
                gfx.fill(0, bottom - 12 + i, w, bottom - 12 + i + 1, (a << 24) | 0x101010);
            }
            gfx.fill(0, top, w, top + 1, 0x50FFAA00);
            gfx.fill(0, bottom - 1, w, bottom, 0x50FFAA00);
        }

        @Override
        public int getRowWidth() { return Math.min(300, this.width - 20); }

        @Override
        protected int scrollBarX() { return centerX + getRowWidth() / 2 + 4; }

        @OnlyIn(Dist.CLIENT)
        private class OreEntry extends ObjectSelectionList.Entry<OreEntry> {
            private final CompactOre ore;
            private final Component label;

            OreEntry(CompactOre ore) {
                this.ore = ore;
                String baseId = ore.getBaseBlockId();
                // Shorten minecraft: prefix for cleaner display
                if (baseId.startsWith("minecraft:")) baseId = baseId.substring(10);

                MutableComponent c = Component.literal(baseId)
                        .withStyle(ChatFormatting.WHITE);
                c.append(Component.literal("  \u00d7" + ore.getMinRolls() + "-" + ore.getMaxRolls())
                        .withStyle(ChatFormatting.GOLD));
                c.append(Component.literal("  " + Math.round(ore.getSpawnProbability() * 100) + "%")
                        .withStyle(ChatFormatting.GREEN));
                this.label = c;
            }

            @Override
            public void renderContent(GuiGraphics gfx, int mx, int my, boolean hov, float pt) {
                int top = this.getContentY();
                int left = this.getContentX();
                int width = this.getContentWidth();
                int height = this.getContentHeight();
                int idx = OreListWidget.this.children().indexOf(this);
                int bg = hov ? 0x30FFFFFF : (idx % 2 == 0 ? 0x15FFFFFF : 0x08FFFFFF);
                gfx.fill(left, top, left + width, top + height, bg);
                gfx.fill(left, top, left + 2, top + height, 0x60FFAA00);
                gfx.drawString(font, label, left + 6, top + 3,
                        hov ? C_WHITE : C_LGRAY);

                if (hov && mx >= left && mx <= left + width && my >= top && my <= top + height) {
                    java.util.List<Component> tips = new java.util.ArrayList<>();
                    String baseId = ore.getBaseBlockId();
                    tips.add(Component.literal(baseId).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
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
        }
    }
}
