$token = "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"
$headers = @{ Authorization = "token $token"; Accept = "application/vnd.github+json" }
$repo = "Xanixsl/Compact-Ores-Port"

$releases = @(
    @{ id = 294397117; mc = "1.19.2"; fv = "1.0.2"; fbv = "1.0.0"; java = "17+"; forge = "Forge 43.x"; fabric = "Fabric Loader 0.15+" },
    @{ id = 294397501; mc = "1.20.1"; fv = "1.0.5"; fbv = "1.0.0"; java = "17+"; forge = "Forge 47.x"; fabric = "Fabric Loader 0.15+" },
    @{ id = 294397596; mc = "1.21.1"; fv = "1.0.2"; fbv = "1.0.0"; java = "21+"; forge = "NeoForge 21.1.x"; fabric = "Fabric Loader 0.15+" },
    @{ id = 294397607; mc = "1.21.4"; fv = "1.0.1"; fbv = "1.0.0"; java = "21+"; forge = "NeoForge 21.4.x"; fabric = "Fabric Loader 0.16+" },
    @{ id = 294397615; mc = "1.21.8"; fv = "1.0.1"; fbv = "1.0.0"; java = "21+"; forge = "NeoForge 21.8.x"; fabric = "Fabric Loader 0.16+" },
    @{ id = 294397622; mc = "1.21.10"; fv = "1.0.1"; fbv = "1.0.0"; java = "21+"; forge = "NeoForge 21.10.x"; fabric = "Fabric Loader 0.16+" },
    @{ id = 294397627; mc = "1.21.11"; fv = "1.0.1"; fbv = "1.0.0"; java = "21+"; forge = "NeoForge 21.11.x"; fabric = "Fabric Loader 0.16+" }
)

foreach ($r in $releases) {
    $mc = $r.mc
    $fv = $r.fv
    $fbv = $r.fbv
    $java = $r.java
    $forgeLoader = $r.forge
    $fabricLoader = $r.fabric
    $forgeJar = "compactores$mc-$fv-forge.jar"
    $fabricJar = "compactores$mc-$fbv-fabric.jar"

    $body = "## Compact Ores Port for Minecraft $mc`n`n"
    $body += "Port of [Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores) by DoubleNegation - rare ores with x3-5 drops.`n`n"
    $body += "### Downloads`n`n"
    $body += "| File | Loader | Version |`n"
    $body += "| :--- | :--- | :---: |`n"
    $body += "| ``$forgeJar`` | Forge / NeoForge | v$fv |`n"
    $body += "| ``$fabricJar`` | Fabric | v$fbv |`n`n"
    $body += "### Requirements`n`n"
    $body += "| | |`n"
    $body += "| :--- | :--- |`n"
    $body += "| **Minecraft** | $mc |`n"
    $body += "| **Java** | $java |`n"
    $body += "| **Forge** | $forgeLoader |`n"
    $body += "| **Fabric** | $fabricLoader + [Fabric API](https://modrinth.com/mod/fabric-api) |`n`n"
    $body += "### Features`n"
    $body += "- Compact ore variants with x3-5 drop multiplier`n"
    $body += "- In-game config GUI with per-ore settings`n"
    $body += "- Ore Browser - add any block from any mod`n"
    $body += "- Auto texture generation for all ores`n"
    $body += "- Retro generation for already-explored chunks`n"
    $body += "- Hot reload via ``/compactores reload```n"
    $body += "- English + Russian localization`n`n"
    $body += "### Install`n"
    $body += "1. Install the mod loader for MC $mc`n"
    $body += "2. Download the JAR file above`n"
    $body += "3. Place it in ``.minecraft/mods/```n"
    $body += "4. Launch the game!`n`n"
    $body += "### Links`n"
    $body += "- [CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)`n"
    $body += "- [GitHub Repository](https://github.com/Xanixsl/Compact-Ores-Port)`n"
    $body += "- [Full Changelog](https://github.com/Xanixsl/Compact-Ores-Port/blob/main/docs/CHANGELOG.md)"

    $bodyEscaped = $body -replace '\\', '\\\\' -replace '"', '\"' -replace "`r`n", '\n' -replace "`n", '\n' -replace "`t", '\t'
    $json = '{"body":"' + $bodyEscaped + '"}'

    try {
        Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases/$($r.id)" -Method Patch -Headers $headers -Body ([System.Text.Encoding]::UTF8.GetBytes($json)) -ContentType "application/json; charset=utf-8" | Out-Null
        Write-Output "UPDATED $mc"
    } catch {
        Write-Output "FAILED $mc - $($_.Exception.Message)"
    }
}

Write-Output "DONE"
