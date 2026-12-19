# 🎨 OpticumeClient — Полная Визуальная База Данных и Архитектура Проекта

> **Документ для ИИ и разработчиков:** визуальное описание интерфейсов (`osu! Lazer / Desire` Main Menu, `ClickGUI` со стилями `System` и `Opticume`), рендер-пайплайна RenderPearl (Vulkan 1.4.323), анимаций, HUD и актуальной карты компонентов клиента (`v1.6.0-mc26.3`).

---

## 🖼️ 1. Дизайн-система и Переключаемые Стили (`ClickGuiStyle`)

Клиент поддерживает два переключаемых визуальных режима для ClickGUI и сопутствующих оверлеев (`ClickGuiStyle` в [`SystemTheme.java`](src/main/java/dev/opticumeclient/client/gui/SystemTheme.java) и [`MenuConfigStore.java`](src/main/java/dev/opticumeclient/client/ui/menu/MenuConfigStore.java)):

### 1.1. Стиль `System` (`ClickGuiStyle.SYSTEM`)
* **Эстетика:** строгий Shadcn / Zinc минимализм с чётким контрастом и `1px` контурами без фонового world-blur (экономия проходов размытия на кадре).
* **Палитра Dark:** `BG #0A0A0A`, `SURFACE #171717`, `ELEVATED #262626`, `BORDER #404040`, `MUTED #A1A1A1`, `PRIMARY #FAFAFA`, `FG #FAFAFA`.
* **Палитра Light:** `BG #FFFFFF`, `SURFACE #FAFAFA`, `ELEVATED #F5F5F5`, `BORDER #E5E5E5`, `MUTED #737373`, `PRIMARY #171717`, `FG #0A0A0A`.
* **Анимация и карточки:** чистый hover-highlight границ, плавное перетекание `darkMix` и предвычисленный на кадр кэш палитры (`PaletteSnapshot`).

### 1.2. Стиль `Opticume` (`ClickGuiStyle.OPTICUME`)
* **Эстетика RenderPearl Liquid Glass:**
  * Размытие мира за окном (`KawaseBlurRenderer`) под контролем `AdaptiveVisualsController` (EMA FPS-бюджет Tier 0..3).
  * Шейдер [`ui_liquid_glass.fsh`](src/main/resources/assets/opticumeclient/shaders/core/ui_liquid_glass.fsh) (`BlurredRectRenderState`): суперэллиптический SDF-край, краевой блик `Fresnel` (`glassFresnel`), преломление UV вдоль нормали и хроматическая дисперсия (`glassRefraction`), настраиваемые параметры `glassIntensity` / `glassBlur` на вкладке `Themes`.
  * Градиентные 4-угловые контуры [`RoundedRectRenderState.submitOutlineGradient`](src/main/java/dev/opticumeclient/client/render/RoundedRectRenderState.java) за **1 draw-call** (без 4× `enableScissor`).
  * Внешний радиальный ореол (`TextureAssets.GLOW_RADIAL`), мягкие угловые акценты и тактильный hover/press карточек.
* **Палитра 27 Встроенных Тем (`ThemeManager.java`: 12 Opticume + 15 Desire) + Кастомные Темы (Экспорт/Импорт `OC_THM1:`):**
  1. 🌸 **Nursultan Alpha** (`#7B61FF` $\to$ `#00E5FF`)
  2. ⚡ **Catlavan Acid** (`#FF2A85` $\to$ `#00F0FF`)
  3. 💜 **Expensive Purple** (`#8A5CF6` $\to$ `#D946EF`)
  4. 🩸 **Rockstar Crimson** (`#FF2E54` $\to$ `#FF8A00`)
  5. ❄️ **Wexside Ice** (`#38BDF8` $\to$ `#6366F1`)
  6. 🤖 **Delta Cyber** (`#00F5A0` $\to$ `#00D9F5`)
  7. 🌌 **Celestial Neon** (`#FF007F` $\to$ `#7928CA`)
  8. ⚡ **ThunderHack** (`#A855F7` $\to$ `#EC4899`)
  9. 🌅 **Astolfo Sunset** (`#FF6B9D` $\to$ `#4ECDC4`)
  10. 🌊 **Rise Ocean** (`#2563EB` $\to$ `#06B6D4`)
  11. 🟢 **DeadCode Matrix** (`#22C55E` $\to$ `#A3E635`)
  12. 👻 **Vape Ghost** (`#3B82F6` $\to$ `#60A5FA`)

---

## 🖥️ 2. ClickGUI — Структура, Анимации и Оптимизации

* **Контроллер окна (`ClickGuiWindowController.java`):**
  * Пресеты размеров: `Compact` (`625 × 375`), `Normal` (`700 × 420`), `Large` (`785 × 470`), `Mini` (`545 × 335`), плюс свободный Drag и Resize с сохранением в `menu.json`.
  * Spring-анимация открытия/закрытия через zero-alloc `UiSpring(0.0f, 380.0f, 0.88f)` и переход вкладок `UiTween` (`0.20s`, `EASE_OUT_QUINT`).
* **Левый Сайдбар (`ClickGuiSidebar.java`):**
  * Сворачиваемый режим (`Expanded` $\leftrightarrow$ `macOS Dock` с гауссовым увеличением иконок) и скользящая анимированная пилюля активной вкладки.
  * Категории и страницы: `All Modules`, `Favorites ★`, `Combat`, `Friends`, `Movement`, `Visuals`, `Optimization`, `Other`, `HUD`, `Themes`, `Events`, `AutoBuy`, `Neuro`, `Configs`, `Scripts`, `Search (Ctrl+F)`, `HUD Editor`.
* **Верхняя панель (`ClickGuiTopBar.java`) и Подсказки (`KeyHintBar.java`):**
  * В TopBar: кнопка сворачивания сайдбара, заголовок страницы + счётчик модулей, анимированный `Toast` (`EASE_OUT_QUINT`), адаптивная кликабельная пилюля поиска (`Search Ctrl+F`), выбор пресета размера, кнопка активной темы, **переключатель стиля `System` / `Opticume`**, фильтр `Bound Only`, кнопка массового сворачивания `Collapse All` и тумблер `Dark / Light`.
  * Внизу правой колонки: контекстная zero-alloc панель **`KeyHintBar`** (`LMB Toggle`, `RMB Settings`, `Star Favorite`, `Ctrl+F Search`, `Esc Close` + отдельные подсказки в режимах бинда/поиска/подстраниц).
* **Сетка модулей и Карточки (`ClickGuiModuleGrid.java`, `ModuleGridFilterCache.java`, `SystemModuleCard.java`, `CardSettingRenderer.java`):**
  * Адаптивная `2/3`-колоночная masonry-сетка с кэшированием отфильтрованного/отсортированного списка модулей в `ModuleGridFilterCache` (0 аллокаций на стационарных кадрах).
  * Плавный dt-инвариантный скролл (`SmoothScrollUtil`), early culling настроек при `expandAnim <= 0.01f`, кэширование форматированных чисел в `NumberSetting`, `IdentityHashMap` для анимаций карточек и плавный 2D HSB + Alpha + Rainbow пикер (`CardColorPickerWidget`).
  * Сворачиваемые подгруппы настроек **`GroupSetting`** (используются в `OpticumeAuraModule`, `TargetEspModule`, `AmbienceModule`) с плавной анимацией высоты и 100% обратной совместимостью плоских JSON-конфигов.
  * Плавающий тултип `ClickGuiTooltipRenderer` с переносом длинных слов (`wrapLines`) и `SystemSearchModal` с `RU->EN` транслитерацией/синонимами (`CommandFix`).
* **Страница `ThemesPage.java`:**
  * Переключатель `System / Opticume`, пресеты и `2×2` слайдеры параметров стекла (`Intensity`, `Refraction`, `Fresnel`, `Blur`), сетка пресетов и кастомных тем, живой редактор цветов элементов и экспорт/импорт `OC_THM1:`.

---

## 📊 3. HUD — 24 Виджета + `HudSnapEngine` + `HudEditorOverlay`

Виджеты свободно перемещаются в `ChatScreen` (`T`) или режиме `HUD Editor` (из ClickGUI):
* **Магнитное выравнивание (`HudSnapEngine.java`):** привязка к краям/центру экрана и к соседним виджетам с точным отступом **`8px`**, с плавно затухающими направляющими (`GuideState`).
* **ПКМ-оверлей (`HudEditorOverlay.java`):** правый клик по любому виджету открывает компактный поповер с тумблером модуля `ON/OFF`, слайдером масштаба (`0.55x .. 1.65x` + кнопка `1.0x`), режимом подложки (`Global / Glass / Solid`), кнопкой `Reset Pos` и быстрым выравниванием для `Watermark`.
* **Список из 24 HUD-модулей (`Category.HUD`) + `BetterTab` (`TabList`):**
  1. `InterfaceModule` (глобальные настройки стиля панелей HUD: `Glass / Dark / Accent` + кэш override-режимов)
  2. `WatermarkHud`
  3. `DynamicIslandHud` *(+ SMTC Music Mode и караоке-лирика)*
  4. `ArrayListHud` *(+ кэш строк/ширин, `Hide HUD`, `Max Rows`)*
  5. `TargetHudModule` *(стили Nursultan / Catlavan / ThunderHack, 2D-голова, HP/броня/тотем)*
  6. `ArmorHud`
  7. `PotionHud`
  8. `CooldownsHud`
  9. `BindsHud`
  10. `StaffListHud`
  11. `RadarHud` *(`2D Radar`)*
  12. `BpsGraphHud` *(`BPS Graph`)*
  13. `TotemCounterHud`
  14. `CoordinatesHud`
  15. `NotificationsHud`
  16. `KeystrokesHud`
  17. `InventoryHud`
  18. `AutoBuyReportHud`
  19. `ServerKeybindsHud`
  20. `SchedulesHud`
  21. `CustomHotbarHud`
  22. `MediaPlayerHud` *(SMTC + обложки + лирика `lrclib.net`)*
  23. `ProfilerHud`
  24. `RotationDebugHud` *(серверный Yaw/Pitch, ошибка GCD, MoveFix, W-Tap)*

---

## 🔮 4. Главное Меню, 3D-Визуалы и MSDF-Рендер

* **Главное меню (`OpticumeMainMenuScreen`, `OsuLazerMenuView`):** режимы `osu! Lazer` (по умолчанию), `Side Right`, `Side Left`, `Split Dock`, `Desire Center`, живая панорама + 21 встроенный фон в `OpticumeGalleryScreen` (плюс загрузка пользовательских обоев через SDL3 `SDLDialog` / Drag & Drop), интерактивный `OsuLogo` и SMTC-виджет, глобальный стеклянный стиль ванильных кнопок (`OpticumeButtonStyle`).
* **TargetESP (`targetesp/*`):** `7` режимов, `16` классов, `35` SPIR-V шейдеров и `12` текстур в `assets/opticumeclient/targetesp/`.
* **Atmosphere 2.0 & Ambience (`AmbienceModule`, `AtmosphereRenderer`, `SkyPipelines`):** `9` процедурных шейдеров неба, 368-байтный UBO (`God Rays`, 3D DDA-частицы, Reverse-Z `Fog Softness`, `Post Grade`, `Vignette`, `Frost`, `Inferno Embers`) и `Shader Quality` (`Fast / Balanced / Ultra`).
* **KillEffect 3D (`Shatter`, `Dissolve`, `Soul`, `Ash`), JumpCircles (`jump_effect.fsh`), MotionBlur, Hands, GlowESP, ShulkerPreview, ViewModel + SwingAnimations (`ViewModelEditorScreen` Bezier P1/P2).**
* **CustomFont (`OpticumeFonts` / `MsdfFontFace`):** 8 MSDF-шрифтов (`sf_regular`, `productsans_regular`, `mainmenu_inter`, `sf_pro_medium`, `sf_pro_semibold`, `sf_pro_bold`, `dreamlinesf`, `eternal_heaven`), `Long2FloatOpenHashMap` для кернинга и кэш `getWidth`/`trimToWidth` без аллокаций.
* **Zero-reflection Scissor & RenderPearl Batching:** прямой `@Shadow` доступ к `scissorStack` в [`ScissorStackAccessor.java`](src/main/java/dev/opticumeclient/mixin/ScissorStackAccessor.java) и [`OpticumeGuiContext.java`](src/main/java/dev/opticumeclient/client/render/font/OpticumeGuiContext.java); **0** прямых вызовов `GL11`/`glBegin`/`glEnd`/`GlStateManager`/`Tessellator`.

---

## 📁 5. Актуальная Структура Репозитория

```text
<PROJECT_ROOT>/
├── AGENTS.md / CLAUDE.md / .cursorrules # Инструкции для ИИ-агентов и правила безопасности
├── README.md / CHANGELOG.md             # Обзор проекта и история версий
├── FULLSYSTEM_SECURITY_AUDIT.md         # Отчёт статического аудита безопасности FullSystem (R1)
├── VISUAL_DATABASE.md                   # Данный документ
├── compile_check_26.py                  # Проверка компиляции (javac --release 25)
├── deploy_26.py                         # Упаковка JAR и деплой в instances\OpticumeClient\minecraft\mods
├── run_java_tests_26.py                 # 15 сьютов / 64 автономных Java-юнит-теста на JDK 25
├── test_suite_26.py                     # Автотест-сьют (8/8 проверок)
├── tests_java/                          # 17 файлов Java-тестов (15 сьютов + TestRunner + TestSupport)
└── src/main/                            # ЕДИНЫЙ КОРЕНЬ (422 Java-файла, 266 файлов ресурсов)
    ├── resources/
    │   ├── fabric.mod.json              # Манифест мода (id: opticumeclient, 1.6.0+mc26.3)
    │   ├── opticumeclient.mixins.json   # Конфигурация 59 миксинов (JAVA_25)
    │   └── assets/opticumeclient/       # icon.png, lang, fonts/msdf, shaders/core (ui_liquid_glass, ui_rounded_rect, targetesp (35), ambience/postfx), обои
    └── java/dev/opticumeclient/
        ├── OpticumeClient.java          # Точка входа ClientModInitializer
        ├── client/
        │   ├── autobuy/                 # Движок AutoBuy, база предметов, парсер цен
        │   ├── bots/                    # Мульти-сессионные боты
        │   ├── combat/                  # RotationManager, CombatRotationEngine, neuro/ (GRU + NeuroDatasetRecorder)
        │   ├── command/                 # 19 клиентских команд, CommandFix, FakePlayerManager, ModuleProfiler
        │   ├── config/                  # ConfigManager, ConfigSerializer, ConfigMigrator, ServerAutoConfigManager, ClipboardCodec
        │   ├── friend/                  # FriendManager
        │   ├── gps/                     # GPS и вейпоинты
        │   ├── gui/                     # ClickGuiScreen, ClickGuiStyle, ClickGuiWindowController, ClickGuiSidebar, ClickGuiTopBar, ClickGuiModuleGrid, ModuleGridFilterCache, SystemTheme, SystemModuleCard, CardSettingRenderer, KeyHintBar, SmoothScrollUtil, ThemesPage, SystemPages, SystemSearchModal, ...
        │   ├── hud/                     # HudManager, HudSnapEngine, HudEditorOverlay, HudPanelRenderer, 23 HUD-виджета (+ TargetHudModule в modules/visuals)
        │   ├── modules/                 # 142 модуля по 7 категориям + ModuleManager + AdaptiveVisualsController
        │   ├── render/                  # Render2DHelper, Render3DHelper, KawaseBlurRenderer, RoundedRectRenderState, BlurredRectRenderState, UiSpring, UiTween, Easing, font/OpticumeFonts, ThemeManager
        │   ├── script/                  # ScriptManager (.oc 2.0)
        │   ├── services/                # ServerEventsService, AnarchyReconnectService, media/, network/, auth/, DiscordRpcService
        │   ├── setting/                 # Setting, BooleanSetting, NumberSetting, ModeSetting, MultiBoxSetting, ColorSetting, BindSetting, RunSetting, TextSetting, GroupSetting
        │   └── ui/                      # OpticumeMainMenuScreen, OsuLazerMenuView, OpticumeGalleryScreen, OpticumeAltScreen, ProxyScreen, ScreenBots
        └── mixin/                       # 59 миксинов под Official Mojang Mappings (включая ScissorStackAccessor)
```
