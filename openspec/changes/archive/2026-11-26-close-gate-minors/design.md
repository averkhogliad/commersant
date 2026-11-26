# Технический проект

## Контекст

База: `main` @ `340f32c` (итог цикла `minor-backlog-2`). Обе неточности унаследованы от правок
этого цикла; поведение продукта корректно.

### Payload-проверки `core`: где именно сверка идёт по именам

| Место | Тип | Форма проверки сейчас | Отношение к требованию |
|---|---|---|---|
| `YearClosedEngineTest.kt:492-495` (`december month closed payload keeps month semantics`) | `MonthClosed` | `assertEquals(setOf("closedMonth", "taxes", "bankUpdate", "priceUpdates"), declaredFieldNames(MonthClosed::class.java))` | **дефект MINOR**: только имена, тип не проверяется |
| `YearClosedEngineTest.kt:399` (`year divisible by five closes without anniversary or lottery in payload and state`) | `YearClosed` | `assertEquals(setOf("closedYear"), declaredFieldNames(YearClosed::class.java))` | та же форма; одно поле, но тип не сверяется |
| `GameEventTest.kt:112-121` (`year closed payload declares only closed year`) | `YearClosed` | множество имён **плюс** отдельный поиск типа по имени: `fields.singleOrNull { it.name == "closedYear" }?.type` | тип проверяется, но не как пара «имя → тип»: две независимые проекции, добавление поля с запрещённым типом ловит только множество имён |
| `YearClosedEngineTest.kt:436` (`year transition publishes only month and year closed`) | `YearClosed` | `assertEquals(listOf("closedYear"), YearClosed::class.java.declaredFields.map { it.name })` | упорядоченное сравнение одного поля; pre-existing INFO (QA Remark 3), не дефект — порядок для одного поля не наблюдаем |
| `GameEventTest.kt:123-141` (`payload types carry no text fields`) | шесть payload-типов | фильтр `field.type == String::class.java` | уже фильтрует по типу, от имён не зависит; не переписывается |
| `YearClosedEngineTest.kt:216-218` | — | helper `declaredFieldNames(type): Set<String>` | используется в `:399` и `:494`; после правки обеих точек должен уступить место типовой проекции |

`design.md` §5 change `harden-events-minors` (`openspec/changes/harden-events-minors/design.md:186-199`)
предписывает:

> - В `YearClosedEngineTest.december month closed payload keeps month semantics` вместо
>   `assertEquals(listOf(...), fields.map { name })` используется сравнение ассоциации
>   «имя → тип»:
>   `assertEquals(mapOf("closedMonth" to YearMonth::class.java, "taxes" to List::class.java,
>   "bankUpdate" to BankUpdate::class.java, "priceUpdates" to List::class.java),
>   fields.associate { it.name to it.type })`. Сравнение не зависит от порядка и одновременно
>   фиксирует отсутствие новых полей.
> - В `GameEventTest.year closed payload declares only closed year` одноэлементные списки
>   заменяются той же ассоциацией `mapOf("closedYear" to Int::class.javaPrimitiveType)`; форма
>   становится единообразной и позиционно-независимой.

и отклоняет альтернативу (`:212`):

> - Сравнивать только `names.toSet()` без типов — отклонено: теряется проверка типов полей.

Фактическая реализация цикла `minor-backlog-2` остановилась на отклонённом варианте: T3 заменил
позиционный список на множество имён. Требование §5 не менялось — расхождения между
`design.md` §5 и кодом нет, есть невыполненная часть решения.

Фактические объявления (источник истины — код):

- `MonthClosed` (`core/src/main/.../domain/event/MonthClosed.kt:13-18`):
  `closedMonth: YearMonth`, `taxes: List<TaxCharge>`, `bankUpdate: BankUpdate`,
  `priceUpdates: List<PriceUpdate>`. Эразированные JVM-типы: `java.time.YearMonth`,
  `java.util.List`, `BankUpdate`, `java.util.List`.
- `YearClosed` (`core/src/main/.../domain/event/YearClosed.kt:13-15`): `closedYear: Int` →
  `Int::class.javaPrimitiveType`.

### Class-KDoc `YearPanelTest`

`YearPanelTest.kt:24-36`, строки 31-33:

> «…Поздравление передаётся production-параметром `message` экрана [PartyScreen], как месячное
> сообщение в [MonthPanelTest], поэтому тест не зависит от кода оверлея.»

Кейс `open year greeting does not change panel values` (`:186-219`) передаёт поздравление в
`PartyScreen(session, paused, onTogglePause, message, onConfirmMessage, modifier)`
(`PartyScreen.kt:71-77`) и утверждает видимость обеих строк баннера (`:210-211`) с
`useUnmergedTree = true`. Строки баннера строит оверлей (`PartyScreen.kt:154`,
`YearGreetingBannerLines`). Значит, тест зависит от того, что оверлей рендерит поздравление;
неверно только утверждение о полной независимости. Верная формулировка: тест не собирает узлы
оверлея сам (нет sibling-узлов), проверяет видимый текст и не зависит от вёрстки оверлея.

## Ограничения

- Не изменяются: `core/src/main`, `ui/shared/src/main`, `ui/gui/src/main`, спеки и артефакты
  прошлых changes.
- Правки — только тестовые файлы: `ui/gui`-тест (KDoc) и `core`-тесты (payload-проверки).
- Доступный стек: `kotlin.test`, JUnit 5; рефлексия JDK уже используется в этих файлах
  (`declaredFields`), новые зависимости не вводятся.
- Мутации выполняются временно в рабочем дереве и откатываются до коммита; в диффе остаются
  только правки проверок и KDoc.
- Порядок `declaredFields` не должен влиять ни на одну затронутую проверку; индексная адресация
  `declaredFields[...]` не вводится.
- Набор запретов не ослабляется: число проверяемых полей и их типов не уменьшается, уникальные
  утверждения затронутых кейсов сохраняются.

## Решения

### 1. Payload-сверка по паре «имя → тип»

#### Решение

- Ввести в `YearClosedEngineTest` helper типовой проекции вместо именного:
  `private fun declaredFieldTypes(type: Class<*>): Map<String, Class<*>> =
  type.declaredFields.associate { field -> field.name to field.type }`.
- `december month closed payload keeps month semantics` (`:492-495`) сравнивает
  `declaredFieldTypes(MonthClosed::class.java)` с картой
  `mapOf("closedMonth" to YearMonth::class.java, "taxes" to List::class.java,
  "bankUpdate" to BankUpdate::class.java, "priceUpdates" to List::class.java)` — дословно по
  `design.md` §5.
- `year divisible by five closes without anniversary or lottery in payload and state` (`:399`)
  сравнивает `declaredFieldTypes(YearClosed::class.java)` с
  `mapOf("closedYear" to Int::class.javaPrimitiveType)`; helper `declaredFieldNames` удаляется
  (других потребителей нет).
- `GameEventTest.year closed payload declares only closed year` (`:112-121`) заменяет
  «множество имён + поиск типа по имени» одной ассоциацией
  `assertEquals(mapOf("closedYear" to Int::class.javaPrimitiveType),
  fields.associate { field -> field.name to field.type })` — по `design.md` §5.
- `YearClosedEngineTest.kt:436` не изменяется: упорядоченное сравнение одного поля не создаёт
  зависимости от порядка, помечено INFO и pre-existing; правка расширила бы объём за пределы
  двух указанных мест.
- `payload types carry no text fields` (`GameEventTest.kt:123-141`) не изменяется: он уже
  фильтрует по типу.

#### Обоснование

- Ассоциация «имя → тип» — ровно та форма, которую предписывает `design.md` §5 и которую цикл
  `minor-backlog-2` не довёл до конца. Она одновременно фиксирует состав полей, отсутствие
  новых полей и типы существующих, и не зависит от порядка `declaredFields` (равенство `Map`
  порядок не учитывает).
- Смена типа существующего поля — реальная регрессия payload-контракта, которую множество имён
  пропускает; это воспроизведение из QA Remark 1.
- Форма `associate { it.name to it.type }` уже применяется в кодовой базе (`MonthMessagesTest`,
  `associateWith`), поэтому читается без пояснений; новых зависимостей не нужно.

#### Рассмотренные альтернативы

- Оставить множество имён и добавить отдельный тест на типы — отклонено: две проекции одного
  факта расходятся при изменении, `design.md` §5 требует одну ассоциацию.
- Сравнивать `Map<String, Class<*>>` через `assertEquals` с картой из `KClass`-ов — отклонено:
  смешивает `KClass` и `Class`, требует конверсии без выигрыша.
- Переписать и `:436` для единообразия — отклонено: pre-existing INFO, вне двух указанных мест;
  упорядоченное сравнение одного поля не наблюдаемо. Расхождение форм (`:399` карта, `:436`
  список) принимается как известное и фиксируется в рисках.

#### Последствия

- Проверки падают при добавлении/удалении поля, переименовании поля и смене типа поля; остаются
  зелёными при перестановке объявления.
- Дифф — два тестовых файла `core`; `core/src/main` не меняется.
- Helper `declaredFieldNames` исчезает; новых неиспользуемых объявлений не остаётся.

### 2. Class-KDoc `YearPanelTest` соответствует проверкам

#### Решение

- В class-KDoc `YearPanelTest` (`:24-36`) заменить финальную фразу строк 31-33 на описание
  фактической зависимости: поздравление передаётся production-параметром `message` экрана
  `PartyScreen` (как месячное сообщение в `MonthPanelTest`); узлы оверлея тест не собирает, но
  утверждает отрендеренные оверлеем строки баннера, поэтому зависит от рендеринга поздравления,
  а не от вёрстки оверлея.
- Изменяется только текст комментария; тело класса, кейсы, снапшоты и импорты не трогаются.

#### Обоснование

- Комментарий — часть доказательной базы теста: неверное утверждение о независимости скрывает,
  что проверка опирается на оверлей, и обесценивает будущий рефакторинг (например, перенос
  строк баннера из оверлея сломает тест, хотя KDoc обещает независимость).
- Формулировка «не собирает узлы оверлея сам и не зависит от его вёрстки» точно покрывает
  проверяемое поведение: `useUnmergedTree = true` и текстовые матчеры не привязаны к структуре
  узлов.

#### Рассмотренные альтернативы

- Удалить фразу без замены — отклонено: теряется причина выбора production-шва, которую KDoc
  обязан фиксировать (иначе следующий автор снова вернёт sibling-узел).
- Оставить фразу и ослабить проверки баннера до «сообщение существует» — отклонено: это
  ослабление проверки и выход за пределы постановки.
- Переписать KDoc других кейсов — отклонено: вне объёма; правится только class-KDoc.

#### Последствия

- Дифф — один файл `ui/gui`-тестов, только строки комментария; поведение и число утверждений
  не меняются.
- Формулировка становится проверяемой чтением: любое утверждение KDoc о зависимости должно
  подтверждаться строкой кейса.

## Риски / Компромиссы

- **Формы `YearClosed`-проверок разойдутся** (`:399` карта, `:436` список) → мера: расхождение
  явно помечено в плане и в критериях как принятое; при следующем касании `:436` приводится к
  карте отдельной задачей.
- **Эразированные типы**: `List::class.java` не различает `List<TaxCharge>` и
  `List<PriceUpdate>` → мера: типы элементов проверяются существующими тестами семантики
  payload (`expectedDecemberMonthClosed`, `payload types carry no text fields`), а
  `declaredFields` в JVM не несёт generic-параметров; альтернативы в рамках теста нет.
- **Синтетические поля `declaredFields`** (например, `$stable` при будущем изменении класса)
  сделают карту неожидаемой → мера: проверка падает явно и с диффом карты, что и требуется
  (payload изменился); маскировать такие поля не нужно.
- **Мутация «смена типа» затрагивает `core/src/main`** → мера: мутация только в рабочем дереве,
  откат до коммита, `git status`/`git diff` проверяются перед коммитом; критерий приёмки
  «`core/src/main` не изменён» относится к коммиту.
- **KDoc-правка не проверяется тестом** → мера: критерий приёмки формулируется как читаемое
  соответствие KDoc строкам кейса, а reviewer сверяет текст с `:210-211`; машинной проверки
  комментария нет и не требуется.

## План миграции и отката

- Сохраняемых данных, форматов и миграций нет.
- Порядок: KDoc `YearPanelTest` → payload-проверки `core` → интеграционный прогон. Порядок
  задач не зависит от их содержания: файлы не пересекаются.
- Откат — реверс тестовых правок и комментария; поведение продукта не затрагивается, откат
  безопасен на любом шаге.

## Стратегия проверки

- `ui:gui:test`: class-KDoc не влияет на исполнение, прогон подтверждает отсутствие случайных
  правок в файле (компиляция и все кейсы `YearPanelTest` зелёные).
- `core:test`: целевые кейсы `december month closed payload keeps month semantics`,
  `year divisible by five closes without anniversary or lottery in payload and state`,
  `year closed payload declares only closed year`, `payload types carry no text fields`.
- Мутационная проверка (временная, с откатом):
  1. смена типа существующего поля `MonthClosed` (`priceUpdates: List<PriceUpdate>` →
     `Array<PriceUpdate>`) → целевой кейс красный; до правки такая мутация остаётся зелёной —
     это и есть доказательство закрытия MINOR;
  2. добавление в `MonthClosed` поля с запрещённым типом (`val note: String`) → красный;
  3. переименование поля `MonthClosed` → красный;
  4. перестановка объявления полей `MonthClosed` без смены типов → зелёный (негативный контроль).
- Интеграционный шаг: `:core:test`, `:ui:gui:test`, `build`; дифф только тестовые файлы;
  `core/src/main`, `ui/shared/src/main`, `ui/gui/src/main`, `openspec/**/specs/**` без изменений.

## Открытые вопросы

Блокирующих нет. Принятые допущения:

- `YearClosedEngineTest.kt:436` остаётся с упорядоченным сравнением одного поля (pre-existing
  INFO); расширение объёма на него не требуется постановкой и не входит в план.
- Проверка `YearClosed` в `YearClosedEngineTest:399` приводится к типовой карте вместе с
  `MonthClosed`: helper общий, иначе он остался бы единственным носителем именной формы.
- Мутация «смена типа» доказывает различие сильнее, чем мутация «добавление поля»: добавление
  поля ловит и множество имён, поэтому в критериях обе мутации указаны отдельно.
