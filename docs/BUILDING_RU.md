# Руководство по сборке

**[![English version](https://img.shields.io/badge/-English_version-white?style=flat-square&logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA2MCAzMCI+PHJlY3Qgd2lkdGg9IjYwIiBoZWlnaHQ9IjMwIiBmaWxsPSIjMDEyMTY5Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI2ZmZiIgc3Ryb2tlLXdpZHRoPSI2Ii8+PHBhdGggZD0iTTAsMEw2MCwzME0wLDMwTDYwLDAiIHN0cm9rZT0iI0M4MTAyRSIgc3Ryb2tlLXdpZHRoPSIyIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjZmZmIiBzdHJva2Utd2lkdGg9IjEwIi8+PHBhdGggZD0iTTMwLDBWMzBNMCwxNUg2MCIgc3Ryb2tlPSIjQzgxMDJFIiBzdHJva2Utd2lkdGg9IjYiLz48L3N2Zz4=)](BUILDING.md)**

Инструкция по сборке Compact Ores Port из исходного кода для всех поддерживаемых версий.

---

## Требования

### Java Development Kit (JDK)

| Версия Minecraft | Необходимый JDK | Скачать |
| :--- | :--- | :--- |
| 1.19.2 | Java 17+ | [Adoptium JDK 17](https://adoptium.net/) |
| 1.20.1 | Java 17+ | [Adoptium JDK 17](https://adoptium.net/) |
| 1.21.1 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.4 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.8 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.10 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |
| 1.21.11 | Java 21+ | [Adoptium JDK 21](https://adoptium.net/) |

Убедитесь, что `JAVA_HOME` указывает на правильную версию JDK:

```bash
# Проверить текущую версию Java
java -version

# Установить JAVA_HOME (Linux/macOS)
export JAVA_HOME=/path/to/jdk-21

# Установить JAVA_HOME (Windows PowerShell)
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21"
```

### Интернет-соединение

Первая сборка скачивает ассеты Minecraft, маппинги и зависимости загрузчика модов. Последующие сборки используют кэшированные файлы.

---

## Сборка одной версии

Каждая версия - отдельный Gradle-проект:

```bash
# Клонировать репозиторий
git clone https://github.com/Xanixsl/Compact-Ores-Port.git
cd Compact-Ores-Port

# Перейти в нужную версию
cd Fabric/1.21.10        # или Forge/1.21.10

# Собрать
./gradlew build          # Linux/macOS
gradlew.bat build        # Windows
```

Выходной JAR будет в `build/libs/`. Ищите файл **без** `-sources` или `-dev` в названии.

---

## Сборка всех версий

Для сборки всех 14 версий сразу используйте скрипт:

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

> **Примечание**: Для сборки всех версий нужны JDK 17 и JDK 21. Возможно, потребуется переключать `JAVA_HOME` между сборкой 1.19.2-1.20.1 (Java 17) и 1.21.1+ (Java 21).

---

## Заметки по версиям

### Fabric-версии

- **Система сборки**: Fabric Loom
- **Зависимости**: Fabric API, Fabric Loader (скачиваются автоматически)
- **NightConfig 3.6.7**: Встроен как jar-in-jar (включён автоматически)
- Версии Loom варьируются: 1.10 (1.19.2) - 1.13-SNAPSHOT (1.21.11)

### Forge-версии (1.19.2, 1.20.1)

- **Система сборки**: ForgeGradle
- **Зависимости**: MinecraftForge (скачивается автоматически)
- **NightConfig**: Предоставляется средой Forge (jar-in-jar не нужен)

### NeoForge-версии (1.21.1+)

- **Система сборки**: NeoGradle или ModDevGradle
- **Зависимости**: NeoForge (скачивается автоматически)
- **NightConfig**: Предоставляется средой NeoForge

---

## Частые проблемы

### `Could not resolve all dependencies`

Убедитесь, что есть интернет-соединение при первой сборке. Gradle должен скачать ассеты Minecraft и библиотеки загрузчика.

### `Unsupported class file major version`

Используется неправильная версия Java. Проверьте таблицу выше и установите `JAVA_HOME` соответственно.

### Нехватка памяти

Если сборка падает с OOM, увеличьте память Gradle в `gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx4G
```

### `Cannot find MCP mappings`

Выполните `./gradlew --refresh-dependencies` для повторного скачивания маппингов.

---

## Настройка IDE

### IntelliJ IDEA

1. Откройте директорию версии как Gradle-проект
2. Дождитесь завершения индексации
3. Выполните `./gradlew genIntellijRuns` (Forge) или используйте встроенные конфигурации Loom (Fabric)
4. Выберите сгенерированную конфигурацию запуска и нажмите Run

### Eclipse

1. Выполните `./gradlew eclipse`
2. Импортируйте проект как существующий Eclipse-проект

### VS Code

1. Установите расширение "Extension Pack for Java"
2. Откройте директорию версии
3. Дождитесь, пока расширение Java обнаружит Gradle-проект
4. Используйте терминал для запуска Gradle-команд

---

## Артефакты сборки

После успешной сборки JAR-файл находится по пути:

```
build/libs/compactores<mc_version>-<mod_version>-<loader>.jar
```

Примеры:
- `build/libs/compactores1.21.10-1.0.0-fabric.jar`
- `build/libs/compactores1.21.10-1.0.1-forge.jar`
