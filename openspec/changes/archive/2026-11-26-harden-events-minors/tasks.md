# Задачи

## 1. Тесты панели: открытое сообщение и прежние значения (`MonthPanelTest`, `YearPanelTest`)

- [ ] 1.1 Техническая (усиление проверки): в `MonthPanelTest` кейс
  `open month message does not change panel values` передаёт построенный `MonthMessage` в
  `PartyScreen(..., message = message, onConfirmMessage = {})`; посторонний `Text`-сиблинг и
  обёртка `Box` удаляются, неиспользуемые импорты — тоже. Убедиться, что `:ui:gui:test --tests
  "*MonthPanelTest"` зелёный, а временная мутация «оверлей перезаписывает значение панели»
  делает кейс красным (мутация откатывается).
- [ ] 1.2 Техническая (усиление проверки): в `YearPanelTest` кейс
  `open year greeting does not change panel values` собирает поздравление
  (`MonthMessage(title = null, line = "", yearGreeting = YearGreetingBanner(...))` из
  `YearGreeting`) и передаёт его `PartyScreen(message = …)`; sibling-`Column`/`Text` удаляются,
  видимость баннера проверяется точным текстом двух строк. Убедиться, что `:ui:gui:test --tests
  "*YearPanelTest"` зелёный, а мутация «оверлей подмешивает значение панели» делает кейс красным.
  Выполнять после 1.1 (общий модуль).
- [ ] 1.3 Техническая (тестовые данные и `stale`): в `MonthPanelTest` земля в `afterMonth`
  меняется на `90.0`, актуальное значение панели — `"90"`; в `stale` добавляются `"200"`,
  `"75"`, `"6000"`. Убедиться, что `:ui:gui:test --tests "*MonthPanelTest"` зелёный, а мутация
  «панель показывает прежнее значение» (подстановка старой строки) делает кейс красным.
  Выполнять после 1.1 (общий файл).

## 2. Тесты компонента: единственный `resume()` и пустой список (`PartyComponentTest`)

- [ ] 2.1 Техническая (усиление проверки): в `PartyComponentTest` кейс
  `manual pause switched off inside the interval is applied only after it closes` дополняется
  утверждением `assertEquals(1, ticker.calls.count { it == TickerCall.RESUME })` после закрытия
  последнего сообщения; существующие утверждения сохраняются. Убедиться, что
  `:ui:shared:test --tests "*PartyComponentTest"` зелёный, а мутация «возобновлять при
  `togglePause` внутри интервала» или «возобновлять дважды» делает кейс красным.
- [ ] 2.2 Техническая (покрытие защитной ветки): добавить кейс
  `empty message list never opens the pause interval`: найти приватный `appendToQueue` через
  `PartyComponent::class.java.declaredMethods.single { it.name == "appendToQueue" }`,
  вызвать с `emptyList<MonthMessage>()`, утверждать пустой `ticker.calls`, `paused == false`,
  `monthMessage == null`; KDoc кейса объясняет причину рефлексии. Убедиться, что
  `:ui:shared:test --tests "*PartyComponentTest"` зелёный, а временное удаление раннего возврата
  `if (messages.isEmpty()) return` делает кейс красным (мутация откатывается, `PartyComponent.kt`
  в коммит не попадает).

## 3. Payload-проверки без порядка `declaredFields` (`YearClosedEngineTest`, `GameEventTest`)

- [ ] 3.1 Техническая (усиление проверки): в `YearClosedEngineTest` кейс
  `december month closed payload keeps month semantics` сравнивает `declaredFields` как
  ассоциацию «имя → тип» (`fields.associate { it.name to it.type }`) с ожидаемой картой
  `closedMonth/taxes/bankUpdate/priceUpdates`; позиционный список удаляется. В `GameEventTest`
  кейс `year closed payload declares only closed year` приводится к той же форме
  `mapOf("closedYear" to Int::class.javaPrimitiveType)`; `payload types carry no text fields`
  сохраняется без изменения. Убедиться, что `:core:test --tests "*YearClosedEngineTest" --tests
  "*GameEventTest"` зелёный, а временная перестановка параметров `MonthClosed` в
  `core/src/main` оставляет тесты зелёными (мутация откатывается) — до правки перестановка
  делает кейс красным.

## 4. Имя и KDoc тега общего оверлея (`PartyScreen`, GUI-тесты)

- [ ] 4.1 Техническая (переименование): `MONTH_MESSAGE_OVERLAY_TAG` переименовать в
  `PARTY_MESSAGE_OVERLAY_TAG`, значение — `"party-message-overlay"`; KDoc — «тег модального
  оверлея сообщений партии: слой поверх доски для начисления месяца и годового поздравления,
  не новый экран». Обновить ссылки в `PartyScreen.kt`, `MonthMessageOverlayTest.kt`,
  `YearGreetingOverlayTest.kt`. Убедиться, что `:ui:gui:test` зелёный, поиск старого имени и
  значения по репозиторию пуст, поведение и разметка оверлея не изменены (diff — только имя,
  значение, KDoc и ссылки).

## 5. Интеграционная проверка

- [ ] 5.1 Техническая (интеграция): прогнать `.\gradlew.bat :core:test`,
  `.\gradlew.bat :ui:shared:test`, `.\gradlew.bat :ui:gui:test`, `.\gradlew.bat build`; приложить
  команду, код возврата и фрагмент вывода. Подтвердить, что дифф содержит только тестовые файлы
  и правку имени/KDoc константы тега, `core/src/main` и `ui/shared/src/main` не изменены,
  в `openspec/changes/**/specs/**` изменений нет.
