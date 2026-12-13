# Compact Ores 1.0.6 — Forge 1.20.1

**Release type:** Fix release
**Minecraft:** 1.20.1
**Loader:** Forge
**Java:** 17

## English

### UI
- New black/white Compact Ores interface with dirt menu backgrounds and a transparent dark overlay in-world.
- Compact rows with centered block icons, aligned name/ID, orange drop multiplier and green spawn chance.
- Centered search and `modid:block` fields; centered footer buttons.
- Ore Browser: clear green Enabled / red Disabled states, `ВКЛ` counter in the top-right, `+N` tooltip.
- Removed the `?` help button. `K` opens Ores by default; mod config opens Settings.

### Worldgen and drops
- `useGetDrops` now selects the real base-block `getDrops` path or the direct loot-table path.
- Per-ore retrogen fingerprints: changing one ore only invalidates that ore.
- Old worlds migrate without a forced mass retrogen.
- Processed chunks are tracked per dimension with a persistent index.
- Player-placed compact ore blocks are never automatically converted back.
- Disabled ores stop generating in new chunks; existing disabled blocks remain but are inert (no drops/XP).

### Fixes
- Atomic TOML writes and save-error reporting.
- Safer registry snapshots and cache invalidation after hot reload.
- Fortune cap, Silk Touch and XP behavior preserved.

### Compatibility
- Existing TOML configs remain compatible.
- Existing worlds migrate safely.
- This release is Forge 1.20.1 only.

## Русский

### Интерфейс
- Новый чёрно-белый интерфейс Compact Ores: фон-грязь в меню и прозрачное затемнение в мире.
- Компактные строки, центрированные иконки, выровненные название/ID, оранжевый множитель и зелёный шанс.
- Центрированные поиск, поле `modid:block` и кнопки футера.
- «Обзор руд»: зелёный `Включено` / красный `Отключено`, счётчик `ВКЛ` справа сверху, подсказка `+N`.
- Убрана кнопка `?`. `K` открывает «Руды», конфиг мода открывает «Параметры».

### Генерация и дроп
- `useGetDrops` теперь реально выбирает между `getDrops` базового блока и прямой loot table.
- Per-ore fingerprints: изменение одной руды затрагивает только её retrogen.
- Старые миры мигрируют без принудительного массового retrogen.
- Индекс обработанных чанков хранится отдельно по измерениям.
- Поставленные игроком compact-блоки не конвертируются обратно.
- Отключённые руды не генерируются в новых чанках; существующие блоки остаются, но не дают дроп/XP.

### Исправления
- Атомарная запись TOML и сообщения об ошибках сохранения.
- Безопасные snapshot-публикации registry и инвалидация кешей после hot reload.
- Fortune cap, Silk Touch и XP сохранены.

### Совместимость
- Старые TOML-конфиги совместимы.
- Старые миры мигрируют безопасно.
- Этот релиз только для Forge 1.20.1.
