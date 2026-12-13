<div align="center">

# Compact Ores Port

**Редкие компактные руды с дропом ×3–5 для Forge и Fabric**

MC 1.19.2 – 1.21.11 · 14 сборок · English / Русский

[![GitHub Releases](https://img.shields.io/badge/Скачать-GitHub%20Releases-181717?style=for-the-badge&logo=github)](https://github.com/Xanixsl/Compact-Ores-Port/releases)
[![CurseForge](https://img.shields.io/badge/CurseForge-Compact%20Ores%20Port-F16436?style=for-the-badge&logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port)
[![License](https://img.shields.io/badge/License-MIT-3DA639?style=for-the-badge)](LICENSE)

[English README](../README.md) · [Issues](https://github.com/Xanixsl/Compact-Ores-Port/issues) · [Changelog](CHANGELOG_RU.md)

</div>

---

## Скачать

JAR-файлы находятся в **[GitHub Releases](https://github.com/Xanixsl/Compact-Ores-Port/releases)** и на **[CurseForge](https://www.curseforge.com/minecraft/mc-mods/compact-ores-port/files)**.

> В репозитории хранится только исходный код. Не скачивайте JAR из дерева репозитория.

**Загрузчики:** Forge и Fabric. NeoForge не поддерживается отдельной сборкой.

---

## Возможности

| | |
|---|---|
| **Компактные руды** | Редкие варианты с дропом в 3–5 раз больше |
| **Автообнаружение** | Находит ванильные и модовые руды |
| **Игровой GUI** | Настройка руд, дропа, шанса и retrogen |
| **Обзор руд** | Добавление любого зарегистрированного блока |
| **Retrogen** | Работает в существующих мирах без сброса |
| **Автотекстуры** | Текстуры с учётом освещения |
| **Hot reload** | `/compactores reload` |
| **Творческая вкладка** | Все компактные руды в одном месте |
| **Локализация** | Английский и русский |
| **Безопасность** | Блоки, поставленные игроком, не откатываются |

---

## Поддерживаемые версии

| Minecraft | Forge | Fabric | Java |
| :-------: | :---: | :----: | :---: |
| 1.19.2 | 1.0.3 | 1.0.1 | 17+ |
| 1.20.1 | **1.0.6** | 1.0.1 | 17+ |
| 1.21.1 | 1.0.3 | 1.0.1 | 21+ |
| 1.21.4 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.8 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.10 | 1.0.2 | 1.0.1 | 21+ |
| 1.21.11 | 1.0.2 | 1.0.1 | 21+ |

Последний полный аудит — **Forge 1.20.1 1.0.6**. Остальные сборки версионируются отдельно.

---

## Установка

### Forge

1. Установите **Forge** для своей версии Minecraft.
2. Скачайте `-forge.jar` из GitHub Releases или CurseForge.
3. Положите JAR в `.minecraft/mods/`.
4. Запустите игру.

### Fabric

1. Установите **Fabric Loader**.
2. Установите **Fabric API**.
3. Опционально установите **Mod Menu**.
4. Скачайте `-fabric.jar` и положите в `.minecraft/mods/`.

---

## Настройка

- Нажмите **K** в игре, чтобы открыть **Руды**.
- Конфиг мода открывает **Параметры**.
- После правки TOML выполните `/compactores reload`.
- Retrogen хранится отдельно для каждого мира и измерения.

### Forge 1.20.1 1.0.6

- Новый чёрно-белый интерфейс, фон-грязь в меню и прозрачность в мире.
- Компактные строки, центрированные иконки, оранжевый множитель и зелёный шанс.
- `useGetDrops` теперь выбирает реальный `getDrops` или прямой loot table.
- Per-ore fingerprints: retrogen затрагивает только изменённую руду.
- Старые миры мигрируют без массового retrogen.
- Атомарная запись TOML и безопасные snapshot-публикации.

[Полные изменения 1.0.6](RELEASE_1.0.6_FORGE.md)

---

## Сборка

Требуется JDK 17 для MC 1.19.2–1.20.1 и JDK 21 для MC 1.21.x.

```bash
cd Forge/1.20.1
./gradlew build
```

Результат: `build/libs/`.

---

## Совместимость

- Старые TOML-конфиги сохраняются.
- Старые миры мигрируют безопасно.
- Компактные блоки, поставленные игроком, не конвертируются обратно.
- Отключённые руды не генерируются; существующие блоки становятся инертными.
- NeoForge-сборок в этом репозитории нет.

---

## Благодарности

Порт: **[Xanixsl](https://github.com/Xanixsl)**.  
Оригинал: **[Compact Ores](https://www.curseforge.com/minecraft/mc-mods/compact-ores)** от **DoubleNegation**.  
Лицензия: [MIT](LICENSE).
