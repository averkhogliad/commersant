# Задачи

## 1. Доказательства в тестах ядра

- [ ] 1.1 Техническая (усиление проверки): в `GameEngineTest` кейс `april close publishes one month closed with full payload after snapshot update` подписать коллектор событий на `UnconfinedTestDispatcher(testScheduler)`, чтобы снапшот читался в момент `tryEmit`; сохранить существующие утверждения о payload и снапшоте и пояснить зависимость комментарием. Убедиться, что `:core:test --tests "*GameEngineTest"` зелёный, а временная перестановка `tryEmit` перед `mutableState.value = current` делает кейс красным (мутация откатывается, в коммит не попадает).
- [ ] 1.2 Техническая (усиление проверки): в `GameEngineTest` кейс `event consumption does not change the snapshot` сравнивать снапшот, прочитанный в обработчике события, с независимо построенным ожидаемым снапшотом и с финальным `engine.state.value`; считать эмиссии `state` (получение события не добавляет эмиссий); привести `assertEquals` к порядку `expected, actual`, удалить дублирующую проверку `events.size` с перепутанными аргументами. Убедиться, что `:core:test --tests "*GameEngineTest"` зелёный, а временная перезапись состояния после публикации события делает кейс красным (мутация откатывается). Выполнять после 1.1 (общий файл).

## 2. Доказательство единственности источника случайности

- [ ] 2.1 Техническая (усиление проверки): в `RootComponentTest` кейс `start and month close share one random source and continue its sequence` считать вызовы `randomSourceFactory` и утверждать `assertEquals(1, factoryCalls)` после подтверждения имени, сохранив `assertSame` на переданный экземпляр и сравнение снапшота с эталоном. Убедиться, что `:ui:shared:test --tests "*RootComponentTest"` зелёный, а временный второй вызов фабрики в `confirmName` делает кейс красным (мутация откатывается, `RootComponent` в коммит не попадает).

## 3. Доказательство trunc-поведения таблиц активов

- [ ] 3.1 Техническая (усиление проверки): в `StartNewGameTest` кейс `keeps trunc behaviour of generated asset tables` зафиксировать эталонное денежное значение конкретного уровня таблицы на фиксированном сиде, для которого отбрасывание и `HALF_UP` дают разные суммы; пояснить уровень, сид и дробную часть комментарием; сохранить проверки целочисленности и масштаба. Убедиться, что `:core:test --tests "*StartNewGameTest"` зелёный, а временная замена `RoundingMode.DOWN` на `HALF_UP` в `truncToMoney` делает утверждение красным (мутация откатывается).

## 4. Соответствие документа изменению `add-month-events`

- [ ] 4.1 Техническая (документ): в `openspec/changes/add-month-events/design.md`, раздел «Событийный контракт и порядок публикации», привести payload `MonthClosed` к реализации (наличие `bankUpdate: BankUpdate`) и `TaxKind` к трём видам (`INCOME`, `HOUSE`, `LAND`, все используются заглушкой в порядке «налог, дом, земля»); сверить остальные утверждения раздела с кодом и править только фактические расхождения. Убедиться, что `openspec validate add-month-events --strict` завершается с кодом 0, а `openspec/changes/add-month-events/specs/**` не изменён.

## 5. Интеграция

- [ ] 5.1 Техническая (интеграция): прогнать `.\gradlew.bat :core:test`, `.\gradlew.bat :ui:shared:test`, `.\gradlew.bat build`, `openspec validate add-month-events --strict` и `openspec validate harden-month-events-minors --strict`; подтвердить кодом возврата и фрагментом вывода. Проверить, что дифф по `main` содержит только тестовые файлы и `openspec/changes/add-month-events/design.md`, а `openspec/changes/add-month-events/specs/**` не изменён.
