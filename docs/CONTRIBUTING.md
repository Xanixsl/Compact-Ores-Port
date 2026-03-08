# Contributing to Compact Ores Port

**[![Русская версия](https://img.shields.io/badge/-Русская_версия-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA5IDYiPjxyZWN0IHdpZHRoPSI5IiBoZWlnaHQ9IjIiIGZpbGw9IiNmZmYiLz48cmVjdCB5PSIyIiB3aWR0aD0iOSIgaGVpZ2h0PSIyIiBmaWxsPSIjMDA1MkI0Ii8+PHJlY3QgeT0iNCIgd2lkdGg9IjkiIGhlaWdodD0iMiIgZmlsbD0iI0QwMjAyOCIvPjwvc3ZnPg==)](CONTRIBUTING_RU.md)**

Thank you for your interest in contributing! This document explains how to get involved.

---

## Ways to Contribute

### 🐛 Bug Reports

Found a bug? Open an [issue on GitHub](https://github.com/Xanixsl/Compact-Ores-Port/issues) with:

- Minecraft version and mod loader (Forge/Fabric)
- Mod version (from the JAR filename or Mod Menu)
- Steps to reproduce the bug
- Expected vs. actual behavior
- Crash log or `latest.log` if applicable
- List of other mods installed (if the issue might be a compatibility problem)

### 💡 Feature Requests

Have an idea? Open an issue with the `enhancement` label describing:

- What the feature would do
- Why it would be useful
- Any implementation ideas (optional)

### 🔧 Pull Requests

Code contributions are welcome! Follow these steps:

1. **Fork** the repository
2. **Create a branch** for your change (`git checkout -b feature/my-change`)
3. **Make your changes** — try to keep them focused on a single issue
4. **Test** your changes in-game for the target Minecraft version
5. **Commit** with a clear message describing what and why
6. **Push** to your fork and open a Pull Request

---

## Code Guidelines

### Project Structure

Each Minecraft version is a standalone Gradle project. When making a change:

- Apply it to **all relevant versions** (Forge + Fabric, all MC versions)
- Test with at least one Forge and one Fabric version
- Ensure the mod still builds: `./gradlew build`

### Code Style

- Follow existing code conventions in the project
- Use meaningful variable and method names
- Keep methods focused — one method, one responsibility
- Add comments only where the logic is non-obvious

### Commit Messages

Use clear, descriptive commit messages:

```
Fix texture resolution for multi-layer ore models

The previous implementation returned the first texture found,
which was the rock base (e.g., netherrack). Now follows the
parent model chain and prioritizes ore-namespace textures.
```

---

## Porting to New Versions

When porting to a new Minecraft version:

1. Copy the closest existing version as a starting point
2. Update `gradle.properties` with new version numbers
3. Update `build.gradle` for the new mod loader version
4. Fix any API changes (imports, method signatures, registry changes)
5. Test all features: ore generation, config screen, texture generation, commands
6. Build and verify the output JAR

### Key Files to Update

- `gradle.properties` — Minecraft version, loader version, mappings
- `build.gradle` — plugin versions, dependency coordinates
- Java sources — any API changes between MC versions
- `fabric.mod.json` / `mods.toml` — mod metadata and dependencies

---

## Testing Checklist

Before submitting a PR, verify:

- [ ] Mod builds without errors (`./gradlew build`)
- [ ] Compact ores generate in a new world
- [ ] In-game config screen opens and saves settings
- [ ] `/compactores reload` works
- [ ] Ore Browser displays blocks correctly
- [ ] Texture generation produces correct overlays
- [ ] Modded ores are detected (if testing with mods)
- [ ] Creative Tab shows all registered compact ores
- [ ] No crash on world load, chunk generation, or block breaking

---

## Questions?

If you have questions about the codebase or want to discuss a change before implementing it, open an issue with the `question` label or start a discussion on the GitHub repository.

---

*Thank you for helping improve Compact Ores Port!*
