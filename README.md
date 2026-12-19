# 🌌 OpticumeClient (Minecraft 26.3 / Java 25 / Vulkan)

**OpticumeClient** (`v1.6.0-mc26.3`) — кастомный визуальный и вспомогательный клиентский мод для **Minecraft 26.3** (Game Drop 2026), разработанный под **Java 25**, **Fabric Loader 0.20.1**, **Fabric API 0.165.2+26.3** и графический стек **Sodium 0.9.3 + Vulkan 1.4.323 (RenderPearl / Blaze3D)**.

---

## ⚡ Быстрый старт

Все команды выполняются из корня репозитория:

```powershell
# 1. Проверить компиляцию (Java 25, 422 исходных Java-файла из src/)
python compile_check_26.py

# 2. Собрать JAR и задеплоить в тестовый инстанс лаунчера (%APPDATA%\ElyPrismLauncher\instances\OpticumeClient\minecraft\mods)
python deploy_26.py

# 3. Запустить полный набор автотестов (8/8 проверок)
python test_suite_26.py

# 4. Запустить автономные Java-юнит-тесты (15 сьютов, 64 проверок на JDK 25)
python run_java_tests_26.py --compile
```

* **Главное меню и AltManager:** кастомное меню в стиле **osu! Lazer / Desire** поверх живой панорамы Minecraft (плюс выдвижная **Gallery** с 21 встроенным фоном), рабочий оффлайн + Microsoft OAuth **AltManager** (с трекером банов и **Proxy Manager**) и стеклянный стиль для всех ванильных кнопок и слайдеров игры.
* **Открыть ClickGUI в игре:** клавиша `Right Shift` (`Правый Shift`) — меню с раздельными переключаемыми стилями **`System`** (Shadcn/Zinc, `1px` контуры, без лишнего world-blur) и **`Opticume`** (Kawase-блюр, Liquid Glass с Fresnel/преломлением и градиентами `ThemeManager`), сворачиваемым сайдбаром / macOS Dock со скользящей пилюлей, тёмной/светлой темой, `KeyHintBar`, поиском `Ctrl+F`, 3-колоночной кэшированной сеткой карточек с `GroupSetting` и плавными анимациями (`UiSpring`/`UiTween`), тултипами, страницами `Themes`, `Events`, `AutoBuy`, `Neuro`, `Configs`, `Friends`, `Scripts` и режимом `HUD Editor`.
* **Перетаскивание виджетов HUD (Drag & Drop):** откройте чат (`T`) или нажмите `HUD Editor` в ClickGUI — магнитное выравнивание с отступом `8px` (`HudSnapEngine`) и плавно затухающими направляющими; правый клик по виджету открывает компактный оверлей `HudEditorOverlay` (вкл/выкл, масштаб, режим фона, сброс позиции).

---

## 🧭 Навигация по документации

| Файл | Назначение | Кто читает |
| :--- | :--- | :--- |
| [`README.md`](README.md) | Обзор проекта, быстрый старт, структура папок, таблицы всех модулей и миксинов | Человек, GitHub, IDE, ИИ |
| [`CHANGELOG.md`](CHANGELOG.md) | Подробная история версий и исправлений по релизам | Человек, GitHub |
| [`FULLSYSTEM_SECURITY_AUDIT.md`](FULLSYSTEM_SECURITY_AUDIT.md) | Статический аудит безопасности `FullSystem`, исключение угроз (R1) и карта перенесённых чистых компонентов | Человек, Ревьюер, Аудитор |
| [`AGENTS.md`](AGENTS.md) | Главный свод правил, ограничений безопасности, архитектуры и пайплайна сборки | Antigravity, Codex, Windsurf, Copilot |
| [`CLAUDE.md`](CLAUDE.md) | Точка входа и инструкции для агентов Claude Code | Claude Code |
| [`.cursorrules`](.cursorrules) | Системные правила для IDE Cursor | Cursor AI |
| [`VISUAL_DATABASE.md`](VISUAL_DATABASE.md) | Полная визуальная база данных: стили `System`/`Opticume`, палитры, координаты UI, рендер-пайплайн | Дизайнер / Разработчик |

---

## 📂 Структура директорий

```text
OpticumeClient/
├── src/                        # Единое дерево исходников (422 Java-файла + 266 файлов ресурсов)
│   └── main/
│       ├── java/dev/opticumeclient/
│       │   ├── OpticumeClient.java         # Главная точка входа мода (ClientModInitializer, MOD_ID = opticumeclient)
│       │   ├── client/
│       │   │   ├── autobuy/                # Подсистема AutoBuy (движок, база предметов, парсер цен, автоселлер)
│       │   │   ├── bots/                   # Менеджер мульти-сессионных ботов (BotSessionManager, BotContext)
│       │   │   ├── combat/                 # Silent RotationManager (GCD, MoveFix Free/Focus) + neuro/ (GruRotationModel, NeuroDatasetRecorder)
│       │   │   ├── command/                # Клиентские команды Brigadier (19 команд, CommandFix RU->EN, .prefix, .macro, .way, .staff, .fakeplayer, .neuro, .script)
│       │   │   ├── config/                 # ConfigManager, ServerAutoConfigManager, ClipboardCodec (Base64 OC_CFG1:/OC_THM1:, сброс baseline)
│       │   │   ├── friend/                 # FriendManager (<gameDir>/opticumeclient/friends.json)
│       │   │   ├── gps/                    # GPS-метки, вейпоинты (.way) и кликабельные координаты в чате
│       │   │   ├── gui/                    # ClickGUI (стили System / Opticume, ClickGuiStyle, KeyHintBar, SmoothScrollUtil, ModuleGridFilterCache), ViewModelEditorScreen, SystemSearchModal, ThemesPage, EventsPage, AutoBuyPage, NeuroPage, ScriptsPage, SystemPages
│       │   │   ├── hud/                    # HudManager, HudSnapEngine (8px snap + fade guides), HudEditorOverlay, HudAlertBus, HudPanelRenderer и 24 перетаскиваемых HUD-виджета
│       │   │   ├── modules/                # 142 модуля по 7 категориям + ModuleManager + пакеты visuals/targetesp, killeffect, ambience, atmosphere, hands
│       │   │   ├── render/                 # Render2DHelper, Render3DHelper, KawaseBlurRenderer, RoundedRectRenderState, BlurredRectRenderState, UiSpring, UiTween, Easing, font/OpticumeFonts, TextureAssets, ThemeManager
│       │   │   ├── script/                 # ScriptManager — hot-reload движок клиентских скриптов (.oc 2.0: on_totem_pop, on_hurt, on_kill, on_chat)
│       │   │   ├── services/               # ServerEventsService, AnarchyReconnectService, media/ (SmtcBridge, LyricsService, CoverArtManager), network/ (ProxyManager), auth/ (MicrosoftOAuthService, BanTrackerStore), DiscordRpcService
│       │   │   ├── setting/                # Настройки модулей (Boolean, Number, Mode, MultiBox, Color, Bind, Run, Text, GroupSetting + visibleWhen)
│       │   │   └── ui/                     # Главное меню osu! Lazer / Desire, Gallery, AltManager, OpticumeButtonStyle, ScreenBots
│       │   └── mixin/                      # 59 Mixin-классов (Official Mojang Mappings, JAVA_25)
│       └── resources/
│           ├── fabric.mod.json             # Метаданные мода OpticumeClient (id: opticumeclient)
│           ├── opticumeclient.mixins.json  # Конфигурация 59 миксинов
│           └── assets/opticumeclient/      # Иконка, локализации, шрифты MSDF, шейдеры TargetESP/UI (ui_liquid_glass, ui_rounded_rect)/PostFX, звуки и текстуры, обои
├── tests_java/                 # Автономные JDK 25 Java-юнит-тесты (15 сьютов, 64 проверки)
├── FULLSYSTEM_SECURITY_AUDIT.md # Полный отчёт статического аудита безопасности FullSystem (R1)
├── .github/workflows/ci.yml    # GitHub Actions CI (JDK 25, ruff, компиляция, test_suite, Java-тесты)
├── CHANGELOG.md                # История версий и изменений
├── compile_check_26.py         # Скрипт проверки компиляции (javac --release 25)
├── deploy_26.py                # Скрипт упаковки JAR и деплоя в инстанс лаунчера
├── run_java_tests_26.py        # Раннер автономных Java-юнит-тестов на JDK 25
└── test_suite_26.py            # Автоматический тест-сьют (8/8 проверок)
```

---

## 🏗️ Архитектура рендеринга и управления

```mermaid
flowchart TD
    A["Minecraft 26.3 (Java 25 + SDL3 + Vulkan 1.4.323)"] --> B["OpticumeClient (onInitializeClient)"]
    B --> C["ModuleManager (142 модулей) & RotationManager & CommandManager (19 команд)"]
    B --> D["HudManager (24 HUD-модуля + Scale + HudSnapEngine + HudEditorOverlay)"]
    A --> E["59 Mixin (Official Mojang Mappings)"]
    E -->|"GuiMixin / AbstractButtonMixin / AbstractSliderButtonMixin"| M["OpticumeMainMenuScreen, AltManager & Стеклянные кнопки"]
    E -->|"InGameHudMixin / GuiGraphicsExtractorMixin / PlayerTabOverlayMixin"| F["Render2DHelper, KawaseBlur, BetterTab & OpticumeFonts (MSDF)"]
    E -->|"GameRendererMixin / LevelRendererMixin / CameraMixin"| G["TargetEspRenderer, KillEffect 3D, MotionBlur, Atmosphere 2.0 & WorldPrimitiveRenderer"]
    E -->|"MouseHandlerMixin / KeyboardHandlerMixin"| H["ClickGuiScreen (System / Opticume + UiSpring/UiTween + SDL3 Input + RU->EN)"]
```

---

## 🧩 Полный список модулей (142 модуля)

| Категория | Кол-во | Модули |
| :--- | :---: | :--- |
| **COMBAT** | 22 | `LegitAuraModule` *(Silent/Client + Neuro GRU)*, `OpticumeAuraModule` *(Silent/Client + MoveFix + Neuro GRU + GroupSetting)*, `TriggerBotModule`, `AimAssistModule`, `AutoTotemModule` *(TNT/Anchor/Mace/Trident + SaveEnchanted + SwapBack)*, `AutoSwapModule` *(Toggle/Wheel + Head Swap)*, `ShieldBreakerModule`, `AntiBotModule`, `NoFriendDamageModule`, `MiddleClickPearlModule`, `AutoCrystalModule`, `AutoAnchorModule`, `MaceHelperModule`, `BackTrackModule`, `HitBoxesModule`, `AutoPotionModule`, `TargetPearlModule`, `BowAimBotModule`, `CriticalsModule`, `FakeLagModule`, `TickBaseModule`, `SpearKillModule` |
| **FRIENDS** | 1 | `MiddleClickFriendModule` *(плюс страница `Friends` в ClickGUI и `.friend`)* |
| **MOVEMENT** | 21 | `SprintModule`, `NoSlowModule`, `VelocityModule`, `NoPushModule`, `NoJumpDelayModule`, `GuiMoveModule`, `AutoToolModule`, `ItemScrollerModule`, `NoWebModule`, `ElytraHelperModule`, `JesusModule`, `SpiderModule`, `NoFallModule`, `AirStuckModule`, `SpeedModule`, `SuperFireworkModule`, `TargetStrafeModule`, `StrafeModule`, `SnapTapModule`, `ScaffoldModule`, `BlinkModule` |
| **VISUALS** | 48 | `PlayerEspModule`, `TargetEspModule` *(7 режимов Desire, GroupSetting)*, `ViewModelModule` *(+ ViewModelEditorScreen)*, `NameTagsModule`, `PopChamsModule`, `KillEffectModule` *(3D `Shatter / Dissolve / Soul / Ash` + `Hide Corpse`)*, `ItemEspModule`, `TracersModule`, `GlowEspModule`, `JumpCirclesModule` *(Desire Effect PostFX + 3D)*, `ParticlesModule`, `ChinaHatModule`, `HitBubblesModule`, `ArrowsModule`, `FullbrightModule`, `TrailsModule`, `CrosshairModule`, `SwingAnimationsModule` *(+ Bezier P1/P2 Editor)*, `CustomFontModule` *(MSDF)*, `ToggleSoundsModule`, `NoRenderModule`, `ZoomModule`, `PredictionsModule`, `AspectRatioModule`, `InterpolateF5Module`, `BlockOverlayModule`, `DamageTintModule`, `SeeInvisiblesModule`, `HandsModule`, `AmbienceModule` *(небо, время, туман, мокрые поверхности + Atmosphere 2.0 God Rays / 3D DDA / PostGrade + GroupSetting)*, `FreeCamModule`, `FreeLookModule`, `ObjectInfoModule`, `BlockESPModule`, `TntTimerModule`, `PotsTimerModule`, `FireworkESPModule`, `ShulkerPreviewModule`, `ItemPhysicsModule`, `MotionBlurModule`, `BetterTabModule`, `BetterInventoryModule`, `NoFovModule`, `NoBobModule`, `PotionFXModule`, `TotemEffectModule`, `HitFXModule`, `BetterChatModule` |
| **OPTIMIZATION** | 5 | `LowFireModule`, `MemoryCleanerModule`, `EntityCullingModule`, `FrameSyncModule`, `VideoOptimizerModule` |
| **OTHER** | 21 | `AssistModule` *(Bundle + Shulker)*, `AutoBuyModule`, `BotsModule`, `AutoAcceptModule`, `LockSlotModule`, `NoInteractModule`, `ServerRPSpoofModule`, `AuctionHelperModule`, `NameProtectModule`, `PanicModule`, `CaptureBypassModule` *(Win32 JNA)*, `DiscordRpcModule` *(Win32 Named Pipe)*, `AutoRespawnModule`, `FastUseModule`, `NoRotateSetModule`, `AntiCheatDetectModule`, `FlagCheckModule`, `AutoDisableModule`, `AntiStaffModule`, `PingSpoofModule`, `PacketLoggerModule` |
| **HUD** | 24 | `InterfaceModule`, `TargetHudModule`, `WatermarkHud`, `DynamicIslandHud` *(+ Music Mode & Karaoke)*, `ArrayListHud`, `StaffListHud`, `RadarHud`, `BpsGraphHud`, `TotemCounterHud`, `CoordinatesHud`, `NotificationsHud`, `KeystrokesHud`, `ArmorHud`, `PotionHud`, `CooldownsHud`, `BindsHud`, `InventoryHud`, `AutoBuyReportHud`, `ServerKeybindsHud`, `SchedulesHud`, `CustomHotbarHud`, `MediaPlayerHud`, `ProfilerHud`, `RotationDebugHud` |

---

## ⚠️ Важные технические особенности Minecraft 26.3

1. **Официальные маппинги (Official Mojang Mappings):**
   * В Minecraft 26.3 обфускация удалена (`GuiGraphicsExtractor`, `DeltaTracker`, `PoseStack`, `Gui.setScreen`, без Intermediary и `refmap.json`).
2. **Ввод через SDL3:**
   * В `Screen.mouseClicked(MouseButtonEvent, boolean)` используются SDL3-коды (`1=LMB, 2=MMB, 3=RMB`), а скан-коды клавиатуры задаются через `InputConstants.KEY_*`.
3. **Ленивая инициализация `ItemStack`:**
   * Все `ItemStack` для иконок HUD создаются лениво, чтобы не вызывать `NullPointerException: Components not bound yet` в `<clinit>`.
4. **Изоляция лаунчера:**
   * Деплой выполняется **только** в тестовый инстанс `%APPDATA%\ElyPrismLauncher\instances\OpticumeClient\minecraft\mods\opticumeclient-26.3.jar`.
