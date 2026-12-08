# Задачи

## 1. Тестовая инфраструктура

- [x] 1.1 Остановка сэмплера в `EstateTradeGameEngineTest`: `try/finally`, daemon-поток,
      `join` с коротким таймаутом; проверка отсутствия живых потоков сэмплера после теста.
- [x] 1.2 Граничные тесты уровней: литералы `1`/`7` в `EstateTradeTest`; константы
      границ — приватные (или `internal`), внешних читателей вне модуля нет.

## 2. Документация контракта

- [x] 2.1 KDoc `GameEngine.estate`: обновление при смене дня и при торговом интенте;
      значение соответствует полю имущества текущего снапшота.

## 3. Проверка

- [x] 3.1 `.\gradlew.bat :core:test --tests "*EstateTradeTest"` и
      `--tests "*EstateTradeGameEngineTest"` — зелёные; доказательство: exit code + маркер.
- [x] 3.2 `.\gradlew.bat :core:test` и `.\gradlew.bat build` — зелёные; доказательство:
      exit code + маркеры.
- [x] 3.3 `openspec validate polish-estate-trade --strict` и
      `openspec validate --all --strict` — зелёные.
- [x] 3.4 Negative scope: `openspec/changes/archive/**` и `openspec/specs/**` не изменены;
      поведение `trade`/`advance`/`bank` не менялось (их тесты зелёные).
