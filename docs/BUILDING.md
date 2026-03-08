# Building Guide

**[![Русская версия](https://img.shields.io/badge/-Русская_версия-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA5IDYiPjxyZWN0IHdpZHRoPSI5IiBoZWlnaHQ9IjIiIGZpbGw9IiNmZmYiLz48cmVjdCB5PSIyIiB3aWR0aD0iOSIgaGVpZ2h0PSIyIiBmaWxsPSIjMDA1MkI0Ii8+PHJlY3QgeT0iNCIgd2lkdGg9IjkiIGhlaWdodD0iMiIgZmlsbD0iI0QwMjAyOCIvPjwvc3ZnPg==)](BUILDING_RU.md)**

This guide covers building Compact Ores Port from source for all supported versions.

---

## Prerequisites

### Java Development Kit (JDK)

| Minecraft Version | Required JDK | Download |
| :--- | :--- | :--- |
| 1.19.2 | Java 17+ | [Adoptium JDK 17](https://adoptium.net/) |
| 1.20.1 | Java 17+ | [Adoptium JDK 17](https://adoptium.net/) |
| 1.21.1 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.4 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.8 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.10 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.11 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |

Make sure `JAVA_HOME` points to the correct JDK version:

```bash
# Check current Java version
java -version

# Set JAVA_HOME (Linux/macOS)
export JAVA_HOME=/path/to/jdk-21

# Set JAVA_HOME (Windows PowerShell)
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21"
```

### Internet Connection

The first build downloads Minecraft assets, mappings, and mod loader dependencies. Subsequent builds use cached artifacts.

---

## Building a Single Version

Each version is a standalone Gradle project:

```bash
# Clone the repository
git clone https://github.com/Xanixsl/Compact-Ores-Port.git
cd Compact-Ores-Port

# Navigate to the desired version
cd Fabric/1.21.10        # or Forge/1.21.10

# Build
./gradlew build          # Linux/macOS
gradlew.bat build        # Windows
```

The output JAR will be in `build/libs/`. Look for the file **without** `-sources` or `-dev` in its name.

---

## Building All Versions

To build all 14 versions at once, use a script:

### Linux / macOS

```bash
#!/bin/bash
for loader in Forge Fabric; do
    for dir in "$loader"/*/; do
        if [[ -f "$dir/build.gradle" ]]; then
            echo "=== Building $loader/$(basename $dir) ==="
            cd "$dir"
            ./gradlew build
            cd ../.. 
        fi
    done
done
```

### Windows (PowerShell)

```powershell
foreach ($loader in @("Forge", "Fabric")) {
    Get-ChildItem "$loader" -Directory | ForEach-Object {
        Write-Host "=== Building $loader/$($_.Name) ===" -ForegroundColor Cyan
        Push-Location $_.FullName
        .\gradlew.bat build
        Pop-Location
    }
}
```

> **Note**: Building all versions requires both JDK 17 and JDK 21 installed. You may need to switch `JAVA_HOME` between building 1.19.2–1.20.1 (Java 17) and 1.21.1+ (Java 21).

---

## Version-Specific Notes

### Fabric Versions

- **Build system**: Fabric Loom
- **Dependencies**: Fabric API, Fabric Loader (automatically downloaded)
- **NightConfig 3.6.7**: Bundled as jar-in-jar (included automatically)
- Loom versions vary: 1.10 (1.19.2) through 1.13-SNAPSHOT (1.21.11)

### Forge Versions (1.19.2, 1.20.1)

- **Build system**: ForgeGradle
- **Dependencies**: MinecraftForge (automatically downloaded)
- **NightConfig**: Provided by Forge runtime (no jar-in-jar needed)

### NeoForge Versions (1.21.1+)

- **Build system**: NeoGradle or ModDevGradle
- **Dependencies**: NeoForge (automatically downloaded)
- **NightConfig**: Provided by NeoForge runtime

---

## Common Issues

### `Could not resolve all dependencies`

Ensure you have an internet connection for the first build. Gradle needs to download Minecraft assets and mod loader libraries.

### `Unsupported class file major version`

You're using the wrong Java version. Check the table above and set `JAVA_HOME` accordingly.

### Out of Memory

If the build fails with OOM, increase Gradle memory in `gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx4G
```

### `Cannot find MCP mappings`

Run `./gradlew --refresh-dependencies` to re-download mappings.

---

## IDE Setup

### IntelliJ IDEA

1. Open the version directory as a Gradle project
2. Wait for indexing to complete
3. Run `./gradlew genIntellijRuns` (Forge) or use Loom's built-in run configs (Fabric)
4. Select the generated run configuration and click Run

### Eclipse

1. Run `./gradlew eclipse`
2. Import the project as an existing Eclipse project

### VS Code

1. Install the "Extension Pack for Java" extension
2. Open the version directory
3. Let the Java extension detect the Gradle project
4. Use the terminal to run Gradle commands

---

## Output Artifacts

After a successful build, the JAR file is located at:

```
build/libs/compactores<mc_version>-<mod_version>-<loader>.jar
```

Examples:
- `build/libs/compactores1.21.10-1.0.0-fabric.jar`
- `build/libs/compactores1.21.10-1.0.1-forge.jar`
