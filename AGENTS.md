# 🚀 OpticumeClient — Документация и Инструкции для ИИ-Агентов

> **Статус проекта (`v1.6.0-mc26.3`, Эпики 1–5 + R1–R3 M1–M4 завершены):** Полный ребрендинг в **OpticumeClient**, главное меню в стиле **osu! Lazer / Desire**, глобальный стеклянный стиль кнопок/слайдеров, оффлайн + Microsoft **AltManager** (с трекером банов и **Proxy Manager**), **ClickGUI с раздельными стилями `System` и `Opticume`**, **MSDF-рендер шрифта**, порт **TargetESP / JumpCircles / Ambience (с Atmosphere 2.0) / KillEffect 3D / Hands / GlowESP**, подсистемы **AutoBuy**, **Bots**, **GPS & 19 Чат-команд**, **Server Events**, модульная система **HUD (24 модуля с масштабом, `HudSnapEngine`, `HudEditorOverlay`, `RotationDebugHud` и SMTC Music Mode)**, **M11**, **Волна 1 (M12 + M13)**, **Волна 2 (M14 + M15)**, **Волна 3 (M16 + M17 + `1.5.1-mc26.3`–`1.5.4-mc26.3`)**, **`1.5.5-mc26.3` (Combat Rotation 2.0)**, **Эпики 1–5 `1.6.0-mc26.3`** и **обновление R1–R3 (`FullSystem` статический аудит безопасности [`FULLSYSTEM_SECURITY_AUDIT.md`](FULLSYSTEM_SECURITY_AUDIT.md), стили `System`/`Opticume`, RenderPearl Liquid Glass, `UiSpring`/`UiTween`, оптимизации GUI и подсистем клиента)**.  
> Проект собран под **Minecraft 26.3 / Java 25 / Sodium 0.9.3 + Vulkan 1.4.323** (`422` исходных Java-файлов, `266` файлов ресурсов (`264` в `assets/` + `fabric.mod.json` + `opticumeclient.mixins.json`), `142` модулей, `59` миксинов, `17` файлов Java-тестов (`15` сьютов, `64/64` тестов), `0` ошибок компиляции, `8/8` автотестов пройдено).

---

## 📌 1. Основная информация и пути

* **Корень репозитория:** текущая рабочая директория проекта (`./`)
* **Навигация по документации:**
  - [`README.md`](README.md) — человекочитаемый обзор проекта, таблицы модулей и структура папок.
  - [`CHANGELOG.md`](CHANGELOG.md) — история версий и список всех изменений проекта.
  - [`FULLSYSTEM_SECURITY_AUDIT.md`](FULLSYSTEM_SECURITY_AUDIT.md) — полный статический аудит безопасности `FullSystem` (R1) и матрица безопасно адаптированных компонентов.
  - [`AGENT_SUBSYSTEMS_MAP.md`](docs/AGENT_SUBSYSTEMS_MAP.md) — подробная карта подсистем M1–M17 и обновлений R1–R3.
  - [`AGENTS.md`](AGENTS.md) — инструкции и правила для ИИ-Агентов (Antigravity, Codex, Windsurf, Copilot).
  - [`TASK_LIST_NEXT.md`](TASK_LIST_NEXT.md) — архив технического плана M6 (все 8 задач выполнены).
  - [`CLAUDE.md`](CLAUDE.md) и [`.cursorrules`](.cursorrules) — точки входа для Claude Code и Cursor IDE.
  - [`VISUAL_DATABASE.md`](VISUAL_DATABASE.md) — полная база данных визуальной архитектуры, цветов и рендер-пайплайна.
* **Исходный код:** `src/` (`422` Java-файлов и `266` файлов ресурсов под Minecraft 26.3 в пакете `dev.opticumeclient.*`, единое каноническое дерево исходников).
* **Целевая версия игры:** Minecraft **26.3** (Game Drop 2026).
* **Рантайм Java:** Java **25** (Microsoft OpenJDK 25): `%APPDATA%\ElyPrismLauncher\java\java-runtime-epsilon\bin\javac.exe`
* **Графический стек:** Fabric Loader `0.20.1`, Fabric API `0.165.2+26.3`, Sodium `0.9.3-beta.1+mc26.3` + **Vulkan 1.4.323** (RenderPearl / Blaze3D).
* **Маппинги:** Официальные Mojang-имена (**Official Mappings**, без Intermediary и без TinyRemapper).

---

## ⚠️ 2. СТРОГИЕ ПРАВИЛА БЕЗОПАСНОСТИ

1. **Изоляция инстансов лаунчера:**
   * Работать и деплоить разрешено **СТРОГО И ИСКЛЮЧИТЕЛЬНО** в тестовый инстанс:
     `%APPDATA%\ElyPrismLauncher\instances\OpticumeClient\minecraft\mods`
     *(Техническое имя тестового инстанса в ElyPrismLauncher: `OpticumeClient`)*.
   * **КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО** читать, изменять или трогать другие папки в `instances/`.
2. **Графика и RenderPearl / Vulkan:**
   * Не использовать устаревшие прямые вызовы OpenGL (`glBegin`, `glEnd`, `GL11`, `GlStateManager`).
   * Использовать `RenderPipelines` и ванильный `GuiGraphicsExtractor` / `BufferBuilder`.
3. **Модели субагентов (условие только для агентов Antigravity):**
   * При вызове субагентов (`invoke_subagent`) в среде **Antigravity** использовать модель **Gemini Flash** (`Model: "flash"`) при наличии большого лимита на Flash для экономии квоты основной модели. Для других ИИ-агентов это ограничение не применяется.
4. **Оформление Walkthrough:**
   * В конце каждого итогового отчёта (`walkthrough.md`) **всегда** писать раздел **«Следующие рекомендуемые действия»** с конкретными шагами для проверки и дальнейшего развития проекта.
5. **Автоматическая отладка логов и UI/Runtime QA (`elyprism-mc-debugger`):**
   * При любых крашах, ошибках запуска, конфликтах Mixin / Vulkan / Sodium / RenderPearl, проблемах `latest.log` или финальной проверке в лаунчере **сразу** активируй скилл `elyprism-mc-debugger` и прогоняй `mc_log_analyzer.py` строго по инстансу `%APPDATA%\ElyPrismLauncher\instances\OpticumeClient`.

---

## 🛠️ 3. Скрипты сборки, проверки и деплоя

Все команды запускать из корня репозитория:

* **Проверка компиляции (`javac --release 25`):**
  ```powershell
  python compile_check_26.py
  ```
* **Запуск автоматических тестов (8/8 проверок):**
  ```powershell
  python test_suite_26.py
  ```
* **Запуск автономных Java-юнит-тестов (15 сьютов, 64 теста на JDK 25):**
  ```powershell
  python run_java_tests_26.py --compile
  ```
* **Сборка jar и деплой в лаунчер (`opticumeclient-26.3.jar`):**
  ```powershell
  python deploy_26.py
  ```

---

## ✅ 4. Карта подсистем (M1 – M17 + R1 – R3)

> Полный список модулей, классов, шейдеров и ссылок вынесен в [`docs/AGENT_SUBSYSTEMS_MAP.md`](docs/AGENT_SUBSYSTEMS_MAP.md), чтобы этот файл оставался < **24 КБ** и не обрезался при загрузке контекста.

Краткая сводка этапов:
* **M1–M6:** ввод SDL3, drag-and-drop HUD, оптимизация FPS/рендера, 3D-матрицы, Ambience и пресеты конфига.
* **M7–M9:** ребрендинг в `OpticumeClient`, Main Menu (Desire), стеклянные кнопки, AltManager, `ClickGUI (System)`, MSDF-шрифт и Desire TargetESP (`35` SPIR-V шейдеров).
* **M10–M11 (`1.2.x`):** 18 HUD-модулей, AutoBuy, Bots, чат-команды (`.help`, `.gps`, `.rct`, `.friend`, `.config`, `.bind`, `.toggle`), Server Events, очистка дублей и `161` неиспользуемой текстуры.
* **M12–M13 (`1.3.0`):** `RotationManager` (`Silent`/`MoveFix`), Combat 2.0 (+8 модулей), Movement & QoL (+13 модулей), Bundles/Shulkers, AuctionHelper.
* **M14–M15 (`1.4.0`):** Privacy (`NameProtect`, `Panic`, `CaptureBypass`), `CommandFix`, Atmosphere 2.0, KillEffect 3D, `9` мировых визуалов (`MotionBlur`, `BlockESP`, `ShulkerPreview` и др.).
* **M16–M17 (`1.5.0`):** HUD 2.0 (scale + SMTC Media/Lyrics), ProxyManager/Microsoft OAuth/Discord RPC, Neuro GRU, Bezier ViewModel Editor, `.oc` Scripts, ProfilerHud.
* **R1–R3 (`1.6.0`):** аудит `FullSystem`, переключаемые стили `SYSTEM`/`OPTICUME` (Liquid Glass), `HudSnapEngine` / `HudEditorOverlay`, оптимизации рендера и `64` Java-теста (`15` сьютов).


