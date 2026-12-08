# ADR 0012: Сборка на JDK 25 LTS с проектными критериями JVM демона

- **ID:** 0012
- **Предмет:** Целевая версия JDK сборки и способ задания JVM демона и toolchain на уровне проекта вместо глобальной настройки Gradle.
- **Дата решения:** 2026-12-09
- **Статус:** принято
- **Автор решения:** заказчик
- **Реестр:** `docs/2_decision_log.md` (ADR 0012)
- **Предшествующие решения:** ADR 0003 (сборочная инфраструктура; JDK 21 toolchain — пересматривается), ADR 0005 (зонтичная структура модулей; ограничение JDK 21 — пересматривается)
- **Зеркала:** `settings.gradle.kts`, `build-logic/src/main/kotlin/commersant.kotlin-jvm.gradle.kts`, `gradle/gradle-daemon-jvm.properties`
- **Обсуждение:** сессия сопровождения сборки, 2026-12-09

---

## 1. Контекст и проблема

ADR 0003 зафиксировал toolchain JDK 21, хотя JDK 25 LTS уже был доступен; в §6 переход на 25 был отмечен как отдельное обновление. Сборка на рабочей машине не запускалась: Gradle 9.9.2 работал на `JAVA_HOME` = JDK 27, toolchain запрашивал JDK 21, а установленный JDK 21 не определялся автоопределением Gradle (не был зарегистрирован в системе). Репозитории автозагрузки toolchain настроены не были, поэтому сборка падала:

```text
Cannot find a Java installation on your machine matching:
{languageVersion=21, vendor=any vendor, ...}.
Toolchain download repositories have not been configured.
```

Временный обход через `org.gradle.java.home` в пользовательском `~/.gradle/gradle.properties` починил сборку, но оказался машинозависимым и не входил в VCS. Требуется воспроизводимая проектная настройка на актуальном LTS.

## 2. Ограничения

| № | Условие | Следствие |
|---|---|---|
| 1 | Принятые ADR не редактируются (`docs/2_decision_log.md` §2 п. 6) | Переход фиксируется новым ADR; ADR 0003 и ADR 0005 остаются историческими записями |
| 2 | Целевые платформы — Windows 10/11 и Linux (ADR 0001) | Критерии JVM демона генерируются с URL для всех поддерживаемых Gradle платформ |
| 3 | Версии зависимостей — в `gradle/libs.versions.toml` (ADR 0003) | Каталог версий не применим к settings-плагинам; версия резолвера фиксируется в `settings.gradle.kts` — единственная точка, доступная до вычисления каталога |
| 4 | Сборка запускается через wrapper без ручных шагов (ADR 0003, ADR 0005) | Путь к JDK не прописывается в VCS; недостающий JDK разрешается штатным механизмом toolchain |
| 5 | `dependencyResolutionManagement` с `FAIL_ON_PROJECT_REPOS` | Новые репозитории в проектных build-файлах не вводятся |

## 3. Решение

### 3.1. Toolchain JDK 25 LTS

Convention plugin `commersant.kotlin-jvm` задаёт `jvmToolchain(25)`. Все модули наследуют toolchain; Kotlin-компиляция и тесты выполняются на JDK 25. Каталог версий не меняется: обновление Kotlin не потребовалось.

### 3.2. Критерии JVM демона

В репозиторий добавлен `gradle/gradle-daemon-jvm.properties`, сгенерированный задачей `updateDaemonJvm --jvm-version=25`. Файл содержит `toolchainVersion=25` и URL автозагрузки для платформ Gradle (FreeBSD/Linux/macOS/Unix/Windows, x86_64 и aarch64). Критерии JVM демона имеют приоритет над `JAVA_HOME` и `org.gradle.java.home`: клиент может быть запущен на другом JDK, демон стартует на подходящем JDK 25.

### 3.3. Автозагрузка toolchain

В `settings.gradle.kts` применён `org.gradle.toolchains.foojay-resolver-convention` версии `1.0.0`. Резолвер используется для разрешения загрузок JDK и для генерации URL в `gradle-daemon-jvm.properties`; после генерации файл самодостаточен для автозагрузки JVM демона.

### 3.4. Отказ от глобальной настройки и локальных путей

Пользовательский `~/.gradle/gradle.properties` с `org.gradle.java.home` и машинозависимые пути в проектном `gradle.properties` не используются. Проект должен собираться из чистого Gradle User Home без ручной настройки JDK: при отсутствии JDK 25 он загружается автоматически.

## 4. Рассмотренные альтернативы

| Альтернатива | Причина отклонения |
|---|---|
| Оставить JDK 21 | Откладывает уже запланированный переход на LTS 25; причина первоначального выбора (проверенность стека) снята успешной сборкой на 25 |
| `org.gradle.java.home` с абсолютным путём в проектном `gradle.properties` | Машинозависимый путь в VCS; ломает воспроизводимость на других машинах и CI |
| Глобальный `~/.gradle/gradle.properties` с `org.gradle.java.home` | Действует на все проекты пользователя; отклонено |
| Только `foojay` без критериев JVM демона | Демон остаётся на случайном JDK (в наблюдаемом случае — 27), toolchain скачивается отдельно; предупреждения Kotlin о неподдерживаемом JDK сохраняются |
| Только критерии JVM демона без `foojay` | Не работает там, где JDK 25 не автоопределяется: генерация URL и автозагрузка недоступны |
| Отдельный `local.properties` | Gradle не читает `local.properties`; свойства JVM читаются раньше settings — проверено, не работает |
| Зарегистрировать JDK 21/25 в системе вручную | Машинная операция вне репозитория; не обеспечивает воспроизводимость сборки на другой машине |
| Отредактировать ADR 0003/0005 на месте | Нарушает неизменность принятых ADR; переход оформляется новым ADR |

## 5. Обоснование

- Требование к JVM демона и toolchain хранится в VCS и не зависит от окружения разработчика или IDE.
- JDK 25 — актуальный LTS; переход был заранее предусмотрен ADR 0003 §6.
- Критерии JVM демона + резолвер покрывают оба случая: JDK 25 найден локально или скачан автоматически.
- Проверка подтвердила работоспособность: `.\gradlew.bat build` завершился `BUILD SUCCESSFUL`, байткод — `major version: 69` (Java 25), демон использовал автоматически загруженный Eclipse Adoptium 25.

## 6. Последствия и принятые риски

| Последствие / риск | Митигация / статус |
|---|---|
| Первая сборка на машине без автоопределяемого JDK 25 скачивает JDK (~200 МБ) в `GRADLE_USER_HOME/jdks` | Разовая загрузка; дальнейшие сборки используют кэш. Наблюдаемый результат: `eclipse_adoptium-25-amd64-windows.2` |
| Первая загрузка требует доступа к Foojay Disco API и зеркалу JDK | Для офлайн-сборки нужен локально автоопределяемый JDK 25; после загрузки кэш работает офлайн |
| Автоматически загруженный JDK не обновляется сам | Версия фиксируется URL в `gradle-daemon-jvm.properties`; обновление — повторный запуск `updateDaemonJvm` |
| На JDK 25 Skiko вызывает предупреждение `Restricted methods will be blocked in a future release` | Сборка и тесты проходят; следить за обновлениями Skiko/Compose при переходе на будущие JDK |
| Клиент Gradle может работать на другом JDK (например, 27) | Критерии JVM демона имеют приоритет; расхождение клиента и демона не влияет на toolchain сборки |

## 7. Провенанс

- Решение заказчика: сессия сопровождения сборки, 2026-12-09 (план A, целевая версия JDK 25 LTS; возврат к `foojay` после отказа от локального пути).
- Нормативная база: Gradle 9.9.2, разделы «Toolchains for JVM projects» (auto-detection, auto-provisioning, toolchain download repositories) и «Gradle Daemon» (Daemon JVM criteria, auto-detection and auto-provisioning).
- Изменения: `build-logic/src/main/kotlin/commersant.kotlin-jvm.gradle.kts` (`jvmToolchain(25)`); `settings.gradle.kts` (foojay-resolver-convention 1.0.0); `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=25`).
- Проверка: `.\gradlew.bat build` — `BUILD SUCCESSFUL`, exit code 0; `javap -verbose` — `major version: 69`; `.\gradlew.bat -q javaToolchains` — JDK 25 из `%USERPROFILE%\.gradle\jdks\eclipse_adoptium-25-amd64-windows.2`.
- Исторические записи: ADR 0003 §2, §4 п. 1, §6 (JDK 21) и ADR 0005 §2 п. 4 (JDK 21) пересматриваются настоящим ADR и не редактируются.
