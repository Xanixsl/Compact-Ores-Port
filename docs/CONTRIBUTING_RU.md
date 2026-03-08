# Участие в проекте

**[![English version](https://img.shields.io/badge/-English_version-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA2MCAzMCI+PHJlY3Qgd2lkdGg9IjYwIiBoZWlnaHQ9IjMwIiBmaWxsPSIjMDEyMTY5Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI2ZmZiIgc3Ryb2tlLXdpZHRoPSI2Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI0M4MTAyRSIgc3Ryb2tlLXdpZHRoPSIyIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjZmZmIiBzdHJva2Utd2lkdGg9IjEwIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjQzgxMDJFIiBzdHJva2Utd2lkdGg9IjYiLz48L3N2Zz4=)](CONTRIBUTING.md)**

Спасибо за интерес к участию! Этот документ объясняет, как вы можете помочь.

---

## Способы участия

### 🐛 Баг-репорты

Нашли баг? Создайте [issue на GitHub](https://github.com/Xanixsl/Compact-Ores-Port/issues) с информацией:

- Версия Minecraft и загрузчик модов (Forge/Fabric)
- Версия мода (из имени JAR-файла или Mod Menu)
- Шаги для воспроизведения бага
- Ожидаемое и фактическое поведение
- Краш-лог или `latest.log` (если применимо)
- Список других установленных модов (если проблема может быть связана с совместимостью)

### 💡 Предложения

Есть идея? Создайте issue с меткой `enhancement`:

- Что должна делать новая функция
- Почему она была бы полезна
- Идеи по реализации (необязательно)

### 🔧 Pull Requests

Контрибуции кода приветствуются! Порядок действий:

1. **Форкните** репозиторий
2. **Создайте ветку** для изменения (`git checkout -b feature/my-change`)
3. **Внесите изменения** — старайтесь фокусироваться на одной задаче
4. **Протестируйте** изменения в игре для целевой версии Minecraft
5. **Закоммитьте** с понятным описанием — что и зачем
6. **Запушьте** в свой форк и откройте Pull Request

---

## Требования к коду

### Структура проекта

Каждая версия Minecraft - отдельный Gradle-проект. При изменениях:

- Применяйте их ко **всем подходящим версиям** (Forge + Fabric, все версии MC)
- Тестируйте минимум одну Forge и одну Fabric версию
- Убедитесь, что мод собирается: `./gradlew build`

### Стиль кода

- Следуйте существующим соглашениям проекта
- Используйте осмысленные имена переменных и методов
- Один метод - одна ответственность
- Комментарии только там, где логика неочевидна

### Сообщения коммитов

Используйте понятные, описательные сообщения:

```
Fix texture resolution for multi-layer ore models

The previous implementation returned the first texture found,
which was the rock base (e.g., netherrack). Now follows the
parent model chain and prioritizes ore-namespace textures.
```

---

## Портирование на новые версии

При портировании на новую версию Minecraft:

1. Скопируйте ближайшую существующую версию как основу
2. Обновите `gradle.properties` с новыми номерами версий
3. Обновите `build.gradle` для нового загрузчика модов
4. Исправьте изменения API (импорты, сигнатуры методов, реестры)
5. Протестируйте все функции: генерация руд, экран настроек, текстуры, команды
6. Соберите и проверьте выходной JAR

### Ключевые файлы для обновления

- `gradle.properties` - версия Minecraft, загрузчика, маппинги
- `build.gradle` - версии плагинов, координаты зависимостей
- Java-исходники - изменения API между версиями MC
- `fabric.mod.json` / `mods.toml` - метаданные мода и зависимости

---

## Чеклист тестирования

Перед отправкой PR проверьте:

- [ ] Мод собирается без ошибок (`./gradlew build`)
- [ ] Компактные руды генерируются в новом мире
- [ ] Экран настроек в игре открывается и сохраняет параметры
- [ ] `/compactores reload` работает
- [ ] Обозреватель руд корректно отображает блоки
- [ ] Генерация текстур создаёт правильные наложения
- [ ] Модовые руды обнаруживаются (если тестируете с модами)
- [ ] Вкладка в креативе показывает все зарегистрированные компактные руды
- [ ] Нет крашей при загрузке мира, генерации чанков или разрушении блоков

---

## Вопросы?

Если есть вопросы по коду или хотите обсудить изменение перед реализацией - создайте issue с меткой `question` или начните дискуссию в репозитории GitHub.

---

*Спасибо за помощь в улучшении Compact Ores Port!*
