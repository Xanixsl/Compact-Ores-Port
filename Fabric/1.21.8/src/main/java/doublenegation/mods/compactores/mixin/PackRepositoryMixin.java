package doublenegation.mods.compactores.mixin;

import com.google.common.collect.ImmutableSet;
import doublenegation.mods.compactores.CompactOres;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

@Mixin(PackRepository.class)
public class PackRepositoryMixin {

    private static final Logger COMPACTORES_LOGGER = LogManager.getLogger("CompactOres/Mixin");

    @Shadow @Final @Mutable
    private Set<RepositorySource> sources;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void compactores$addPackSource(CallbackInfo ci) {
        COMPACTORES_LOGGER.info("[CompactOres] PackRepository mixin fired — injecting lazy pack source");

        Set<RepositorySource> newSources = new LinkedHashSet<>(this.sources);
        newSources.add((consumer) -> {
            Path rpPath = CompactOres.getResourcePackPath();
            if (rpPath == null) {
                COMPACTORES_LOGGER.warn("[CompactOres] Pack source called but resourcePackPath is still null");
                return;
            }

            File rpDir = rpPath.toFile();
            if (!rpDir.exists() || !new File(rpDir, "pack.mcmeta").exists()) {
                COMPACTORES_LOGGER.warn("[CompactOres] Pack dir or pack.mcmeta missing: {}", rpDir);
                return;
            }

            COMPACTORES_LOGGER.info("[CompactOres] Creating pack from: {}", rpDir.getAbsolutePath());

            PackLocationInfo locationInfo = new PackLocationInfo(
                    "compactores_generated",
                    Component.literal("Compact Ores Port"),
                    PackSource.BUILT_IN,
                    Optional.empty()
            );

            Pack pack = Pack.readMetaAndCreate(
                    locationInfo,
                    new PathPackResources.PathResourcesSupplier(rpDir.toPath()),
                    PackType.CLIENT_RESOURCES,
                    new PackSelectionConfig(true, Pack.Position.BOTTOM, false)
            );
            if (pack != null) {
                consumer.accept(pack);
                COMPACTORES_LOGGER.info("[CompactOres] Resource pack '{}' registered successfully", pack.getId());
            } else {
                COMPACTORES_LOGGER.error("[CompactOres] Pack.readMetaAndCreate() returned null!");
            }
        });
        this.sources = ImmutableSet.copyOf(newSources);
        COMPACTORES_LOGGER.info("[CompactOres] Lazy pack source injected ({} total sources)", this.sources.size());
    }
}
