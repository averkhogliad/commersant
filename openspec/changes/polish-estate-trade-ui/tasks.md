# Задачи

## 1. Тестовая инфраструктура estate-trade UI

- [ ] 1.1 Техническая: добавить `ui/shared/src/test/.../startup/PartyTestHarness.kt` —
      управляемый scope estate-trade кейсов: `GameEngine` и `PartyComponent` на одном
      scope; по умолчанию `Dispatchers.Unconfined`; режим фонового daemon-потока
      `estate-trade-ui-test-<seq>`; `close()` отменяет scope, выполняет `join` с
      таймаутом 2 000 мс, завершает executor с ожиданием 2 с и проверяет отсутствие
      живого потока harness. Убедиться, что `.\gradlew.bat :ui:shared:test` проходит.
- [ ] 1.2 Техническая: перевести estate-trade кейсы `PartyComponentTest` на
      `PartyTestHarness().use { ... }` (Kotlin `use` — `try/finally`); добавить
      dedicated leak-кейс с фоновым диспетчером, доказывающий, что поток работает в
      теле теста и отсутствует после `close()`; при падении тела теста очистка всё
      равно выполняется, исходное исключение не маскируется. Убедиться, что
      `.\gradlew.bat :ui:shared:test` проходит.

## 2. Граничные литералы и KDoc

- [ ] 2.1 Техническая: заменить в `TestSessions` размер таблиц `AssetPrices` на литерал
      `11` (ёмкость таблиц оригинала, не игровая граница `[1..7]`); в estate-trade
      граничных кейсах использовать литералы уровней `7` и `1`,
      запасов `200.0`/`75.0`, количеств `201`/`76` и точных границ `200`/`75`;
      убедиться, что `grep` по `ui/shared/src/test` и `ui/gui/src/test` не находит
      `MIN_LEVEL`, `MAX_LEVEL`, `LEVELS_COUNT`. Проверить
      `.\gradlew.bat :ui:shared:test` и `.\gradlew.bat :ui:gui:test`.
- [ ] 2.2 Техническая: дополнить KDoc `EstatePanelState`, `PartyComponent.estatePanel`,
      `EstateOperationMessages` и `EstatePanel` четырьмя пунктами: источник истины —
      снапшот; пауза и восстановление ручной паузы; единая очередь сообщений; причины
      отказа. Инспекция: `git diff` производственного кода содержит только комментарии,
      исполняемые строки не изменены. Проверить `.\gradlew.bat :core:test`.
- [ ] 2.3 Техническая: интеграционная проверка и negative scope: `.\gradlew.bat
      :ui:gui:test`, `.\gradlew.bat :ui:shared:test`, `.\gradlew.bat :core:test` —
      exit 0, `BUILD SUCCESSFUL`, 0 failed; `openspec validate
      polish-estate-trade-ui --strict` — exit 0; `git diff --name-only` не содержит
      `openspec/specs`, `openspec/changes/archive`, `core/.../application/estate`,
      `core/.../domain/session`, `ui/tui`, `app/tui`; в `ui/shared/src/main` и
      `ui/gui/src/main` изменены только KDoc/видимость констант; новых зависимостей нет.
