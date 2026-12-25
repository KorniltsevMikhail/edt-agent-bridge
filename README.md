# EDT Agent Bridge (EDT 2025.1 Edition)

**MCP-плагин для 1C:Enterprise Development Tools 2025.1.5**, связывающий внешние ИИ-агенты (Codex, Claude Code, Cursor, Antigravity и любые MCP-клиенты) с живым проектом EDT через нативные BM/EMF/BSL API.

> Форк [Nspection/edt-agent-bridge](https://github.com/Nspection/edt-agent-bridge) (основанного на [CodePilot1C](https://github.com/ondysss/codepilot1c-edt)), адаптированный для **1C:EDT 2025.1.5** и расширенный нативными инструментами для динамических списков, условного оформления форм, колонок реквизитов, корневой `Configuration` и вложенных подсистем.

[Установка через Update Site](#-установка-в-1cedt-202515) · [Отличия от оригинала](#-чем-форк-отличается-от-оригинала) · [Подключение ИИ-агента](#-подключение-ии-агента) · [Сборка из исходников](#-сборка-из-исходников) · [Страница Update Site](https://korniltsevmikhail.github.io/edt-agent-bridge/)

---

## ⚡ Установка в 1C:EDT 2025.1.5

Постоянный **Eclipse p2 Update Site** (GitHub Pages):

```text
https://korniltsevmikhail.github.io/edt-agent-bridge/
```

1. Откройте в 1C:EDT: **Справка → Установить новое ПО…** (`Help → Install New Software…`).
2. Нажмите **Добавить…** (`Add…`), укажите имя `EDT Agent Bridge (2025.1)` и адрес:
   ```text
   https://korniltsevmikhail.github.io/edt-agent-bridge/
   ```
3. Выберите категорию **EDT Agent Bridge (EDT 2025.1)** → компонент `EDT Agent Bridge (EDT 2025.1)`.
4. Нажмите **Далее**, примите лицензию AGPL-3.0, подтвердите установку неподписанного контента (`Trust Selected`) и **перезапустите EDT**.

> **Важно:** идентификаторы bundle/feature `com.codepilot1c.*` сохранены для совместимости workspace. **Не устанавливайте** этот плагин параллельно с оригинальным CodePilot1C или upstream-версией Bridge для EDT 2026.1.

---

## 🔍 Чем форк отличается от оригинала

Оригинальный [Nspection/edt-agent-bridge](https://github.com/Nspection/edt-agent-bridge) (`main`) разрабатывается под **1C:EDT 2026.1** и требует обновлённых OSGi-пакетов, которых нет в EDT 2025.1. Ветка `edt-2025.1` этого форка решает совместимость с **EDT 2025.1.5** и добавляет практические доработки для повседневной разработки конфигураций 1С:

| Область | Оригинал (`Nspection/edt-agent-bridge`) | Этот форк (`edt-2025.1`) |
|---|---|---|
| **Целевая версия EDT** | 1C:EDT 2026.1 | **1C:EDT 2025.1.5** (Windows x64, JDK 17) |
| **Сборка p2 update-site** | Maven/Tycho + Python-скрипты и target platform | **Автономный Java-сборщик** [`tools/BuildBridge2025.java`](tools/BuildBridge2025.java) — компиляция и p2-упаковка одной командой против локальной EDT без Maven/Python |
| **Динамические списки (`DynamicListExtInfo`)** | Нет нативной настройки через рецепты | **Нативная поддержка `DynamicListExtInfo`** (`FormDynamicListHelper`): произвольный запрос, основная таблица, автозаполнение, поля и параметры списка |
| **Условное оформление формы (`ConditionalAppearance.dcssca`)** | Нет отдельных MCP-инструментов | Новые инструменты **`inspect_form_conditional_appearance`** и **`mutate_form_conditional_appearance`** (`FormConditionalAppearanceHelper`) для чтения и изменения `.dcssca` через EMF/BM |
| **Колонки реквизитов формы** | Частичная поддержка без дополнительных колонок | Инициализация `FormAttributeColumn` через нативную фабрику EDT, патчинг `view`/`edit`, полная поддержка **`FormAttributeAdditionalColumns`** (`inspect`, `apply_form_recipe`, `remove_column`) |
| **Корневая `Configuration.mdo`** | `update_metadata` не принимал корневой FQN | Поддержка `target_fqn: "Configuration"` / `"Configuration.<Имя>"` в `update_metadata` (версия, синоним, поставщик, комментарий и т.д.) + защита от случайного `rename`/`delete` |
| **Вложенные подсистемы** | `Subsystem.Parent.Subsystem.Child` возвращал `METADATA_NOT_FOUND` | Полная поддержка вложенных подсистем на любую глубину в `update_metadata` (`target_fqn` и `children_ops`), `get_metadata_details` и `EdtExtensionService` с корректным `forceExport` всех `.mdo` |
| **Набор инструментов (`plugin.xml`)** | Расширенный слой с Vanessa/TestClient/runtime/merge | **Сфокусированный набор для разработки в EDT**: BSL-семантика, метаданные, формы, СКД, права, отладка, редакторы и диагностика (без несовместимых с 2025.1 runtime-модулей) |

### Что нового по коммитам поверх `upstream/main` (`a938823`)
1. **Адаптация под EDT 2025.1.5 и автономный p2-сборщик** — сняты зависимости, отсутствующие в 2025.1 (`infobases.sync.v2`, `md.ui.presentation`), расширен диапазон `standaloneserver.core.config`, адаптированы сервисы сравнения/макетов/экспорта/ИБ, добавлен [`tools/BuildBridge2025.java`](tools/BuildBridge2025.java).
2. **`DynamicListExtInfo` и `ConditionalAppearance.dcssca`** — добавлены `FormDynamicListHelper`, `FormConditionalAppearanceHelper` и MCP-инструменты `inspect_form_conditional_appearance` / `mutate_form_conditional_appearance`.
3. **Фабричная инициализация `FormAttributeColumn` и `view`/`edit`** — корректное создание колонок реквизитов через EDT-фабрику и обновление видимости/редактируемости.
4. **`FormAttributeAdditionalColumns`** — инспекция, добавление/обновление через `apply_form_recipe` и удаление через `mutate_form_model` (`remove_column`).
5. **Корневой `Configuration` в `update_metadata`** — изменение свойств `Configuration.mdo` (включая повышение `<version>`) и запрет удаления/переименования корня конфигурации.
6. **Вложенные подсистемы (`Subsystem.<A>.Subsystem.<B>...`)** — разрешение non-containment ссылки `Subsystem.subsystems` (включая русские маркеры `Подсистема`), обновление через `target_fqn` и `children_ops`, корректный `forceExport` родительской и дочерних подсистем, плюс модульные тесты (`NestedSubsystemUpdateMetadataTest`).

---

## 🛠 Основные возможности плагина

- **Семантика BSL**: поиск символов, типов, определений, ссылок, иерархии вызовов, графа вызовов, структуры модулей, ранжированный BM25-поиск по коду.
- **Нативные метаданные через BM API**: создание, обновление, переименование, удаление объектов и подчинённых элементов, корневая `Configuration`, вложенные подсистемы, права ролей, предопределённые данные.
- **Управляемые формы**: инспекция дерева элементов и реквизитов, `apply_form_recipe`, `mutate_form_model`, динамические списки (`DynamicListExtInfo`), дополнительные колонки (`FormAttributeAdditionalColumns`), условное оформление (`ConditionalAppearance.dcssca`), обработчики событий и генерация заглушек BSL.
- **СКД, макеты и расширения**: инспекция и модификация схем компоновки данных, просмотр и рендер макетов, операции с расширениями и внешними объектами.
- **Диагностика и стандарты 1С**: чтение маркеров проблем EDT/BSL, сводки ошибок, обогащение ссылками на стандарты v8std.
- **Редакторы и отладка**: открытие/переключение вкладок редактора, снимки, настройка и управление отладкой, точки останова и просмотр стека/переменных.

---

## 🔌 Подключение ИИ-агента

1. В 1C:EDT откройте **Окно → Параметры → EDT Agent Bridge** (`Window → Preferences → EDT Agent Bridge`).
2. Скопируйте готовую конфигурацию MCP-сервера (URL на `127.0.0.1` + bearer-токен) в конфиг вашего ИИ-клиента.
3. Сервер слушает только `loopback` (`127.0.0.1`) и защищён локальным bearer-токеном — **не публикуйте токен**.
4. Для проверки подключения вызовите `edt_bridge_status`, затем `edt_capabilities`.

---

## 🏗 Сборка из исходников

Для сборки под 1C:EDT 2025.1.5 **не требуются** Maven, Tycho, Python или исходники CodePilot — достаточно установленной **1C:EDT 2025.1.5** и **JDK 17**:

```powershell
& "C:\Program Files\1C\1CE\components\axiom-jdk-full-17.0.16+12-x86_64\bin\java.exe" `
  tools/BuildBridge2025.java `
  --edt-home "C:\Program Files\1C\1CE\components\1c-edt-2025.1.5+34-x86_64" `
  --java-home "C:\Program Files\1C\1CE\components\axiom-jdk-full-17.0.16+12-x86_64" `
  --qualifier 20261225edt2025
```

На выходе в `dist/` формируется готовый локальный **p2 update-site ZIP** (`edt-agent-bridge-1.4.0.<qualifier>-update-site.zip`), который можно сразу установить в EDT через **Справка → Установить новое ПО → Добавить → Архив…**.

---

## 📄 Лицензия и происхождение

- **Лицензия:** [GNU AGPL v3.0](LICENSE).
- **Оригинальный проект:** [Nspection/edt-agent-bridge](https://github.com/Nspection/edt-agent-bridge).
- **Исходная основа:** [CodePilot1C](https://github.com/ondysss/codepilot1c-edt).
- Полный перечень авторства, заимствований и уведомлений о лицензиях сохранён в [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
