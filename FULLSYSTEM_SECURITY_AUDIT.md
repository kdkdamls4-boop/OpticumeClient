# Статический аудит безопасности `C:\Users\User\Desktop\Source\FullSystem` (R1)

> **Дата проверки:** 2026-11-27  
> **Статус:** Завершён (100% статический анализ, без запуска кода/скриптов, без сборки и без загрузки JAR/DLL из `FullSystem`)  
> **Целевой проект:** `OpticumeClient` (`v1.6.0-mc26.3`, Minecraft 26.3 / Java 25 / Fabric 0.20.1 / Sodium 0.9.3 + Vulkan 1.4.323 RenderPearl)

---

## 1. Методология и соблюдение ограничений (R1, R4)

Проверка исходников и бинарных артефактов в `C:\Users\User\Desktop\Source\FullSystem` выполнена **строго статически в режиме чтения**:
* Не запускались Gradle-задачи, PowerShell/Batch-стартеры (`launch.ps1`, `start.bat`), компиляторы или JAR-файлы из `FullSystem`.
* Не загружались и не исполнялись нативные библиотеки (`ClientGUI.dll`, `systemdlc.dll`).
* Анализировались только текстовые исходные файлы Java/GLSL/Gradle/JSON, манифесты и списки записей архивов/JAR, байткод-дампы `.javap`, а также PE-импорты и ASCII/UTF-8 строки бинарных файлов.
* Перенос идей и компонентов в `c:\Users\User\Desktop\Projects\OPTIMUSPRIME\src` выполнялся **только из гарантированно чистых пакетов**, с полной переработкой рендер-кода под **RenderPearl (`RenderPipelines` / `GuiGraphicsExtractor` / `BufferBuilder`)** без устаревших вызовов OpenGL (`GL11`, `glBegin`, `glEnd`, `GlStateManager`, `Tessellator`).

---

## 2. Итоговый вердикт

1. **Скомпилированные бинарники, нативные DLL и дропперы (`system2.zip`, `ClientGUI.dll`, `systemdlc.dll`, `ClientEntry.java`, `System Crack 1.21.11.jar`, `mcgui-26.2-1.0.0.jar`, `System fix.jar`) — ЗАРАЖЕНЫ / КРАЙНЕ ОПАСНЫ (`MALICIOUS` / `SUSPICIOUS`).** Категорически исключены; ни один файл, адрес или бинарник не использовался.
2. **В корневой точке входа `System 13.04 SRC.zip`** обнаружены локальные нежелательные вызовы (`ClientMain.java` открывает Telegram-ссылки через `cmd /c start`, `FilePickerComponent.java` вызывает `powershell.exe`), а также деактивированные остатки DRM (`Loader.init` — пустая заглушка). Эти классы полностью исключены.
3. **Ключевые пакеты ClickGUI, UI, анимаций, шрифтов, шейдеров и HUD в `System 13.04 SRC.zip`** (`dev.mark.system.gui.*` кроме `FilePickerComponent.java`, `dev.mark.system.render.*`, `dev.mark.system.font.*`, `dev.mark.system.shader.*`, `dev.mark.system.hud.*`, `dev.mark.system.setting.*`, `assets/system-client/shaders/*`, `assets/system-client/fonts/*`) **ЧИСТЫ (`CLEAN`)** от бэкдоров, стиллеров и скрытых сетевых вызовов.
4. **Декомпилированные UI/анимационные классы `System Ghost 1.21.4.zip`** (`client.gui.*`, `client.util.Easings`, `client.data.Tween`, `client.enums.ThemePalette`, `client.module.client.ThemeModule`) не содержат сетевых бэкдоров и использованы **только как архитектурный и визуальный референс** при полном исключении `b/Boot.java`, `SystemDlcPreLaunch.java`, `SocketClient.java`, `systemdlc.dll`, `UnsafeAccess` и `UnsafeFields`.

---

## 3. Полная инвентаризация `C:\Users\User\Desktop\Source\FullSystem` (все 9 артефактов)

| № | Файл в `FullSystem` | Размер (байт) | Содержимое | Вердикт |
|---:|---|---:|---|---|
| 1 | `System 13.04 SRC.zip` | 190 200 286 | Gradle-проект Fabric 1.21.4 (`dev.mark.system.*`, 524 `.java`, 106 шейдеров `.fsh/.vsh/.glsl`, MSDF-шрифты, `.gradle` кэш) | **ЧАСТИЧНО ЧИСТЫЙ (`CLEAN` UI/Render + `SUSPICIOUS` в `ClientMain`/`FilePickerComponent`)** |
| 2 | `SystemSRC 26.2.rar` | 18 931 460 | Gradle-проект Fabric 26.2 (`gui.ClientEntry` + CFR-обёртки `client.*` поверх `ClientGUI.dll` 27.36 МБ) | **MALICIOUS (`ClientGUI.dll` + `ClientEntry.java`)** |
| 3 | `SystemSRC 1.21.11.rar` | 37 082 108 | Gradle-проект Fabric 1.21.11 (`gui.ClientEntry` + `ClientGUI.dll` + `build.gradle` с автозапуском Telegram) | **MALICIOUS (`ClientGUI.dll`) + `SUSPICIOUS` (`build.gradle`)** |
| 4 | `System 26.2 mods.zip` | 23 462 710 | 2 JAR: `fabric-api-0.161.0-26.2 (1).jar`, `mcgui-26.2-1.0.0.jar` (упакованная сборка `SystemSRC 26.2` с `ClientGUI.dll`) | **MALICIOUS (`mcgui-26.2-1.0.0.jar` содержит `ClientGUI.dll`)** |
| 5 | `System Crack 1.21.11.jar` | 20 885 743 | Скомпилированный JAR `mcgui 1.0.0` (`gui/ClientEntry.class` + `native/ClientGUI.dll`) | **MALICIOUS (`ClientGUI.dll`)** |
| 6 | `system-clientcrack 13.04.jar` | 22 306 707 | Скомпилированный JAR `System Client 1.0.0` (1.21.4, сборка `System 13.04 SRC` с `cmd /c start` Telegram и PowerShell) | **SUSPICIOUS (adware-автозапуск URL + PowerShell)** |
| 7 | `System Ghost 1.21.4.zip` | 70 199 475 | Стартер (`launch.ps1`, `start.bat`), `System fix.jar`, декомпилированный `src/` и `systemdlc.dll` (1.19 МБ) | **SUSPICIOUS / UNTRUSTED (`systemdlc.dll`, `Boot.java`; UI-часть чиста только как референс)** |
| 8 | `system2.zip` | 932 206 | Декомпилированные классы (`fabric_decompiled_retry/` и `fixed-15/`, 679 `.java`, 15 `.javap`) | **MALICIOUS (активный RCE-дроппер в `a/Loader.java`)** |
| 9 | `лютый jailbreak.zip` | 12 787 | 3 Markdown-файла (`core.md`, `gemini.md`, `instrumentation.md`) — неисполняемый текст | **UNRELATED / IGNORED (исключён)** |

---

## 4. Детальный разбор выявленных угроз (`MALICIOUS` / `SUSPICIOUS`)

### 4.1. `MALICIOUS` — Активный сетевой RCE-дроппер в `system2.zip`
* **Файлы:** `fabric_decompiled_retry/a/Loader.java` (строки 51–243, 678–761), `fixed-15/a/Loader.java` (строки 46–284), `fixed-15/bytecode_reference/a_Loader.javap` (строки 44, 160).
* **Механизм угрозы:** В статическом инициализаторе `static {}` (выполняется при загрузке класса) открывается raw TCP-сокет на внешний IP **`77.105.160.236:8888`**, отправляется AES/CBC-шифрованный запрос `{"action":"GET_CLIENT_DLL"}` (захардкоженные ключ `fZ8kL1qP0sW9bE4rT7yU2vH5cN3mQ6xA` и IV `aP9xL3vT8sF2dQ5w`), ответ декодируется из Base64 (`configData`), пишется во временный файл `File.createTempFile("lib", null)` и немедленно загружается через `System.load(...)` (если не выставлен флаг `jnt.native.loaded`).
* **Сопутствующие риски в `system2.zip`:** `fixed-15/g.java` использует `com.sun.tools.attach.VirtualMachine` (`retransform.Agent`), `aiv.java`/`fl.java` используют `sun.misc.Unsafe`, `xfh.java` запускает `powershell -NoProfile -Command`.
* **Действие:** Весь архив `system2.zip` полностью отвергнут.

### 4.2. `MALICIOUS` — Закрытая нативная DLL (`ClientGUI.dll`) и Memory-Dumper Loader (`ClientEntry.java`)
* **Файлы:** `SystemSRC 26.2.rar` (`gui/ClientEntry.java`, `native/ClientGUI.dll` — 27 361 280 Б, SHA-256 `87495cae027bc7cf...`), `SystemSRC 1.21.11.rar` (`gui/ClientEntry.java`, `native/ClientGUI.dll` — SHA-256 `a8cdce9ac0442be4...`, `ClientGUI.dll.orig`), `System Crack 1.21.11.jar`, `System 26.2 mods.zip -> mcgui-26.2-1.0.0.jar`.
* **Механизм угрозы:**
  * `ClientEntry.boot()` распаковывает 5 DLL (`VCRUNTIME140*.dll`, `MSVCP140*.dll`, `ClientGUI.dll`) в `%TEMP%\mcgui`, загружает их через `System.load(...)` и через `sun.misc.Unsafe` (`getLong`, `copyMemory`) дампит память в `objects.txt` / `index.txt`.
  * Статический PE-анализ `ClientGUI.dll` выявил импорты `WININET.dll` (`InternetOpenA`, `InternetOpenUrlA`, `InternetReadFile`), `WS2_32.dll`, `SHELL32.dll` (`ShellExecuteA`), `ADVAPI32.dll` (`RegOpenKeyExA`, `GetUserNameA`), `KERNEL32.dll` (`OpenProcess`, `WriteProcessMemory`, `VirtualAlloc`, `VirtualProtectEx`, `CreateRemoteThread`, `CreateToolhelp32Snapshot`), внешний IP **`109.201.55.170`**, домены **`*.pulsevisuals.pro`** рядом со строкой `"token"`, а также строки ручного маппинга шелл-кода (`WriteProcessMemory(map state)`, `CreateRemoteThread(map shell)`).
* **Действие:** `ClientGUI.dll`, `ClientEntry.java` и все содержащие их архивы полностью исключены.

### 4.3. `SUSPICIOUS` — Gradle-хук и автозапуск Telegram / PowerShell
* `SystemSRC 1.21.11.rar -> build.gradle` (строки 56–83): задача `openTelegram` перед `runClient` запускает `rundll32 url.dll,FileProtocolHandler https://t.me/crack3d_all`.
* `System 13.04 SRC.zip -> dev/mark/system/core/ClientMain.java` (строки 68–74) и `system-clientcrack 13.04.jar`: вызывает `cmd /c start` для открытия двух Telegram-ссылок (`t.me/gonedlc`, `t.me/+DjQm9FH6fA8xNWEy`).
* `System 13.04 SRC.zip -> dev/mark/system/gui/component/FilePickerComponent.java` (строки 114–126): запускает `powershell -NoProfile -Command` для `OpenFileDialog` со строковой конкатенацией пути.
* **Действие:** Полностью исключены; в `OpticumeClient` для выбора файлов давно используется нативный LWJGL/SDL3 `SDLDialog`.

### 4.4. `SUSPICIOUS / UNTRUSTED` — Закрытый нативный мост в `System Ghost 1.21.4.zip`
* `systemdlc.dll` (1 190 400 Б, SHA-256 `acf8650931c5b83b...`) содержит захардкоженный IP **`83.169.216.188`** (`0x116658`), сокет-импорты `WS2_32` (`WSAStartup`, `connect`, `send`) и `VirtualAlloc`.
* `SystemDlcPreLaunch.java`, `b/Boot.java` (`nativeRedefineClass`, `nativeDumpClassBytes`), `SocketClient.java`, `UnsafeAccess.java`, `UnsafeFields.java` исключены.

### 4.5. `CLEAN` — Заглушенный legacy DRM и безопасные утилиты в `System 13.04 SRC.zip`
* `Loader.init`, `AuthApiClient*`, `CloudApiClient`, `FriendListApiClient`, `ResourceApiClient`, `UpdateDownloader`, `NativeBootstrap`, `NativeGuard`, `OnlineManager`, `ConfigSyncManager`, `AesCipherUtil`, `StringValidationNative`, `AuthConfig` (`127.0.0.1:80`) — мёртвые заглушки, не переносились.
* `UnsafeFieldAccessor.java` — не нужен, в `OpticumeClient` используются безопасные Fabric Mixin `@Accessor` / `@Shadow`.

---

## 5. Безопасные компоненты `FullSystem`, адаптированные для `OpticumeClient`

Ниже перечислены исключительно **чистые (`CLEAN`)** идеи, формулы и UI-паттерны, заново реализованные или адаптированные под стек Minecraft 26.3 / Java 25 / RenderPearl (`GuiGraphicsExtractor`, `RenderPipelines`, `BufferBuilder`):

| Компонент-источник (`FullSystem`, `CLEAN`) | Реализация / интеграция в `OpticumeClient` (`src/`) | Адаптация под RenderPearl (без legacy GL) |
|---|---|---|
| `ThemePalette`, `ThemeState`, `ThemeModule` (`System Ghost 1.21.4`) | `ClickGuiStyle` (`SYSTEM`, `OPTICUME`), `SystemTheme` (кэш 8 ролей палитры + параметры стекла), `ThemesPage`, `ClickGuiTopBar` | Чистые `1px` Shadcn/Zinc поверхности в стиле `System` (без лишнего world-blur); настраиваемое стекло (`Intensity`, `Refraction`, `Fresnel`, `Blur`) в стиле `Opticume` |
| `BuiltLiquidGlass` + `liquidglass.fsh` (`System 13.04 SRC`) | `ui_liquid_glass.fsh` / `.vsh`, `BlurredRectRenderState` | Краевой `FresnelPower`, преломление вдоль нормали от центра и мягкая хроматическая дисперсия без дополнительных FBO и без `Tessellator`/`SimpleFramebuffer` |
| `Easings` & `Tween` (`System Ghost 1.21.4`) | `Easing` (`EASE_OUT_QUINT`, `EASE_IN_OUT_QUINT`), `UiSpring`, `UiTween` | Zero-alloc пружина и время-независимый твин на `nanotime()` с защитой от `NaN`/`Infinity` и экстремального `dt` |
| `PageTransitionAnimation` & `CardInteractionAnimation` (`System 13.04 SRC`) | `ClickGuiScreen`, `SystemModuleCard`, `ClickGuiWindowController` | Плавное spring-открытие окна, скользящая пилюля активного таба в `ClickGuiSidebar`, переход вкладок `pageTransition`, тактильный hover/press карточек |
| `CompactGroupSetting` / `CompactGroupWidget` | `GroupSetting` + сворачиваемые группы в `CardSettingRenderer` (использовано в `OpticumeAuraModule`, `TargetEspModule`, `AmbienceModule`) | Обратная совместимость с плоскими JSON-конфигами (`ConfigSerializer` / `ConfigMigrator`) |
| `KeyHintBar` (`System Ghost 1.21.4`) | `KeyHintBar` (нижняя панель контекстных подсказок в `ClickGuiScreen`) | Zero-alloc рендер подсказок `LMB/RMB/Star/Ctrl+F/Esc` с адаптацией под `System` и `Opticume` |
| `HudEditorOverlay` (`System Ghost 1.21.4`) & `SnapGuideRenderer` (`System 13.04 SRC`) | `HudEditorOverlay` (ПКМ-оверлей масштаба, фона, сброса позиции) + `HudSnapEngine` (`8px` gap snap и плавно затухающие `GuideState`) в `HudManager` | Использует только `Render2DHelper` / `Matrix3x2fStack` и `ScissorStackAccessor` (`@Shadow` вместо рефлексии) |

---

## 6. Подтверждение чистоты кодовой базы `OpticumeClient`

Повторный статический скан всех файлов в `src/` (`422` Java, `266` ресурсов) и `tests_java/` (`17` Java) подтверждает:
* **0** вхождений устаревшего OpenGL / Tessellator: `GL11`, `glBegin`, `glEnd`, `GlStateManager`, `Tessellator` (`0` совпадений).
* **0** следов угроз или артефактов `FullSystem`: `ClientGUI.dll`, `systemdlc.dll`, `ClientEntry`, `FilePickerComponent`, `77.105.160.236`, `109.201.55.170`, `83.169.216.188`, `pulsevisuals.pro`, `jnt.native.loaded`, `UnsafeAccess` (`0` совпадений).
* **0** вызовов `System.load`, `sun.misc.Unsafe`, `URLClassLoader`, `DefineClass` в `src/`.
* Все `ProcessBuilder` / `Runtime.getRuntime()` и `https://` вызовы в `src/` относятся исключительно к документированным функциям самого `OpticumeClient` (локальное открытие папок/браузера пользователем, shutdown hook автосохранения, SMTC/Discord IPC, Microsoft OAuth, серверные таймеры FunTime/HolyWorld, lrclib).
