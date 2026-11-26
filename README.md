# «Коммерсантъ» — ремейк игры 1991 года

Многомодульный Kotlin/JVM-проект: общее игровое ядро и взаимозаменяемые
UI-адаптеры. Стек зафиксирован ADR 0001: Compose Desktop (GUI, v1),
Mosaic (TUI, v2), Compose Multiplatform (Android, v3, опционально).

## Сборка

```bash
./gradlew build          # Linux/macOS
.\gradlew.bat build      # Windows
```

Запуск GUI:

```bash
./gradlew :app:desktop:run
```

Запуск TUI (нужен настоящий терминал: Gradle и IDE не дают TTY):

```bash
./gradlew :app:tui:run
```

## Модули

| Модуль | Назначение |
|---|---|
| `core/` | домен, правила, события, event-loop, порты; чистый Kotlin |
| `ui/` | зонтичная группа UI-адаптеров (ADR 0006) |
| `ui/shared/` | фреймворк-нейтральные Decompose-компоненты запуска (без Compose-вёрстки) |
| `ui/gui/` | адаптер Compose Desktop |
| `ui/tui/` | адаптер Mosaic (v2) |
| `app/desktop/` | точка входа GUI, wiring, сборка дистрибутива |
| `app/tui/` | точка входа TUI; без графического стека (ADR 0005) |
| `build-logic/` | convention plugins Gradle |

## Документация

- `docs/README.md` — база знаний по оригиналу и ремейку.
- `docs/adr/` — архитектурные решения (стек, контракт движка и UI, события времени, деньги `BigDecimal`).
- `openspec/specs/` — действующие требования к поведению ремейка.
- `docs/original/` — логика оригинала.
- `reverse/` — реверс-инжиниринг.

## Лицензии

Код — GPL-3.0 (`LICENSE.txt`). Документация — CC BY-NC-SA 4.0
(`LICENSE.docs.md`). Контент оригинала не лицензируется проектом (ADR 0002).
