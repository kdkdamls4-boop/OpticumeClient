package dev.opticumeclient.tests;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.config.ConfigAutoSaveService;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.config.WindowLifecycleController;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.OpticumeAuraModule;
import dev.opticumeclient.client.modules.movement.VelocityModule;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.modules.visuals.AmbienceModule;
import dev.opticumeclient.client.modules.visuals.FullbrightModule;
import dev.opticumeclient.client.modules.visuals.GlowEspModule;
import dev.opticumeclient.client.modules.visuals.TargetEspModule;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.setting.ColorSetting;
import dev.opticumeclient.client.setting.ModeSetting;
import dev.opticumeclient.client.setting.MultiBoxSetting;
import dev.opticumeclient.client.setting.NumberSetting;
import dev.opticumeclient.client.setting.Setting;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Standalone unit & integration tests for Policy 4A (selective auto-save & protected configs),
 * Policy 3A (minimize prompt & window lifecycle), hybrid dirty tracking, and crash recovery.
 */
public final class ConfigAutoSaveTest {
    private ConfigAutoSaveTest() {
    }

    public static void runAll() {
        TestSupport.test("ConfigDirtyTracker tracks all setting types, module states, HUD edits, and clears on revert or load", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                ConfigDirtyTracker tracker = ConfigDirtyTracker.getInstance();
                TestSupport.assertFalse(tracker.isDirty(), "freshly initialized config is clean");

                ModuleManager mm = ModuleManager.getInstance();
                Module fullbright = mm.getModule(FullbrightModule.class);
                Module velocity = mm.getModule(VelocityModule.class);
                TargetEspModule targetEsp = mm.getModule(TargetEspModule.class);
                GlowEspModule glowEsp = mm.getModule(GlowEspModule.class);
                OpticumeAuraModule aura = mm.getModule(OpticumeAuraModule.class);
                AmbienceModule ambience = mm.getModule(AmbienceModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright present");
                TestSupport.assertNotNull(velocity, "Velocity present");
                TestSupport.assertNotNull(targetEsp, "TargetEsp present");
                TestSupport.assertNotNull(glowEsp, "GlowEsp present");
                TestSupport.assertNotNull(aura, "OpticumeAura present");
                TestSupport.assertNotNull(ambience, "Ambience present");

                // 1. Module enable/disable + revert
                boolean origVel = velocity.isEnabled();
                velocity.setEnabled(!origVel);
                TestSupport.assertTrue(tracker.isDirty(), "module enable marks dirty");
                velocity.setEnabled(origVel);
                TestSupport.assertFalse(tracker.isDirty(), "reverting module state clears dirty via Layer 2 diff");

                // 2. Module keyBind + revert
                int origBind = fullbright.getKeyBind();
                fullbright.setKeyBind(origBind + 1);
                TestSupport.assertTrue(tracker.isDirty(), "keybind change marks dirty");
                fullbright.setKeyBind(origBind);
                TestSupport.assertFalse(tracker.isDirty(), "reverting keybind clears dirty");

                // 3. MultiBoxSetting.toggle / set
                MultiBoxSetting targets = findSetting(glowEsp, MultiBoxSetting.class);
                TestSupport.assertNotNull(targets, "MultiBoxSetting present on GlowEsp");
                String firstOpt = targets.getOptions().get(0);
                boolean origMulti = targets.isEnabled(firstOpt);
                targets.toggle(firstOpt);
                TestSupport.assertTrue(tracker.isDirty(), "MultiBoxSetting.toggle marks dirty");
                targets.set(firstOpt, origMulti);
                TestSupport.assertFalse(tracker.isDirty(), "reverting MultiBoxSetting clears dirty");

                // 4. ColorSetting.setRainbow / setThemeSync / setValue
                ColorSetting color = findSetting(targetEsp, ColorSetting.class);
                TestSupport.assertNotNull(color, "ColorSetting present on TargetEsp");
                boolean origRainbow = color.isRainbow();
                color.setRainbow(!origRainbow);
                TestSupport.assertTrue(tracker.isDirty(), "ColorSetting.setRainbow marks dirty");
                color.setRainbow(origRainbow);
                TestSupport.assertFalse(tracker.isDirty(), "reverting ColorSetting.setRainbow clears dirty");

                // 5. NumberSetting, ModeSetting, BooleanSetting
                NumberSetting num = findSetting(aura, NumberSetting.class);
                ModeSetting mode = findSetting(aura, ModeSetting.class);
                BooleanSetting bool = findSetting(ambience, BooleanSetting.class);
                TestSupport.assertNotNull(num, "NumberSetting present");
                TestSupport.assertNotNull(mode, "ModeSetting present");
                TestSupport.assertNotNull(bool, "BooleanSetting present");

                double origNum = num.getValue();
                double step = Math.max(0.01, num.getStep());
                double nextNum = (origNum + step <= num.getMax()) ? (origNum + step) : (origNum - step);
                num.setValueClamped(nextNum);
                TestSupport.assertTrue(tracker.isDirty(), "NumberSetting change marks dirty");
                num.setValue(origNum);
                TestSupport.assertFalse(tracker.isDirty(), "reverting NumberSetting clears dirty");

                String origMode = mode.getMode();
                mode.cycle();
                TestSupport.assertTrue(tracker.isDirty(), "ModeSetting change marks dirty");
                mode.setMode(origMode);
                TestSupport.assertFalse(tracker.isDirty(), "reverting ModeSetting clears dirty");

                boolean origBool = bool.isEnabled();
                bool.setValue(!origBool);
                TestSupport.assertTrue(tracker.isDirty(), "BooleanSetting change marks dirty");
                bool.setValue(origBool);
                TestSupport.assertFalse(tracker.isDirty(), "reverting BooleanSetting clears dirty");

                // 6. HudManager.DraggableWidget user move/scale vs non-dirty external sync/clamp
                HudManager.DraggableWidget widget = HudManager.getInstance().getWidgets().get(0);
                float origX = widget.getX();
                float origY = widget.getY();
                float origScale = widget.getScale();

                widget.syncExternalPosition(origX + 15.0f, origY + 15.0f);
                widget.clampDisplayToViewport(800.0f, 600.0f);
                TestSupport.assertFalse(tracker.isDirty(), "syncExternalPosition and clampDisplayToViewport never mark dirty");
                widget.syncExternalPosition(origX, origY);

                widget.setPosition(origX + 25.0f, origY + 10.0f);
                TestSupport.assertTrue(tracker.isDirty(), "user setPosition marks dirty");
                widget.setScale(origScale + 0.15f);
                TestSupport.assertTrue(tracker.isDirty(), "user setScale marks dirty");
                TestSupport.assertTrue(cm.loadConfig("Default"), "loadConfig resets dirty state");
                TestSupport.assertFalse(tracker.isDirty(), "loadConfig leaves dirty=false");
            });
        });

        TestSupport.test("Policy 4A: Default auto-saves, custom defaults to AS=OFF & !Protected, Protected blocks writes and forks on Save", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
                ConfigDirtyTracker tracker = ConfigDirtyTracker.getInstance();

                // Policy 4A defaults
                TestSupport.assertTrue(policy.isAutoSaveEnabled("Default"), "Default has Auto-Save ON by default");
                TestSupport.assertFalse(policy.isProtected("Default"), "Default is not Protected by default");
                TestSupport.assertTrue(policy.isProtected("FunTime"), "FunTime built-in preset is Protected");
                TestSupport.assertFalse(policy.isAutoSaveEnabled("FunTime"), "FunTime built-in preset has AS=OFF");
                TestSupport.assertFalse(policy.setProtected("FunTime", false), "Cannot unprotect built-in preset");
                TestSupport.assertFalse(policy.setAutoSave("FunTime", true), "Cannot enable AS on built-in preset");

                // Default auto-saves quietly when dirty
                Module velocity = ModuleManager.getInstance().getModule(VelocityModule.class);
                TestSupport.assertNotNull(velocity, "Velocity present");
                boolean origVel = velocity.isEnabled();
                velocity.setEnabled(!origVel);
                TestSupport.assertTrue(tracker.isDirty(), "Default is dirty after edit");
                cm.saveActiveConfigQuietly();
                TestSupport.assertFalse(tracker.isDirty(), "Default auto-saved quietly and became clean");

                // Save custom config -> Policy 4A: autoSave=false, protected=false
                TestSupport.assertTrue(cm.saveConfig("MyPvP"), "saved custom config MyPvP");
                TestSupport.assertFalse(policy.isAutoSaveEnabled("MyPvP"), "new custom config starts with AS=OFF");
                TestSupport.assertFalse(policy.isProtected("MyPvP"), "new custom config starts with Protected=false");

                Path myPvpPath = gameDir.resolve("opticumeclient").resolve("configs").resolve("MyPvP.json");
                String beforeEdit = Files.readString(myPvpPath, StandardCharsets.UTF_8);

                // Quiet save with AS=OFF must NOT overwrite MyPvP.json, must write _recovery.json instead
                velocity.setEnabled(origVel);
                TestSupport.assertTrue(tracker.isDirty(), "MyPvP marked dirty");
                cm.saveActiveConfigQuietly();
                TestSupport.assertEquals(beforeEdit, Files.readString(myPvpPath, StandardCharsets.UTF_8),
                        "MyPvP.json untouched by quiet save when AS=OFF");
                TestSupport.assertTrue(tracker.isDirty(), "MyPvP remains dirty until explicit Save");
                TestSupport.assertTrue(Files.exists(ConfigRecoveryManager.getInstance().getRecoveryFile().toPath()),
                        "_recovery.json written when AS=OFF");

                // Protected custom config blocks delete, AS toggle, and quiet saves, and forks on explicit saveConfig("MyPvP")
                TestSupport.assertTrue(policy.setProtected("MyPvP", true), "Protected enabled on MyPvP");
                TestSupport.assertFalse(policy.setAutoSave("MyPvP", true), "Cannot enable AS while Protected");
                TestSupport.assertFalse(cm.deleteConfig("MyPvP"), "Protected config cannot be deleted");

                TestSupport.assertTrue(cm.saveConfig("MyPvP"), "explicit save on Protected config saves to derived copy");
                TestSupport.assertEquals("MyPvP Custom", cm.getActiveConfigName(), "explicit save forked Protected config to MyPvP Custom");
                TestSupport.assertEquals(beforeEdit, Files.readString(myPvpPath, StandardCharsets.UTF_8),
                        "original Protected MyPvP.json stayed untouched");

                // Built-in read-only preset saveHudChangeQuietly must NOT fork <name> Custom
                TestSupport.assertTrue(cm.loadConfig("FunTime"), "loaded FunTime");
                velocity.setEnabled(!velocity.isEnabled());
                cm.saveHudChangeQuietly();
                TestSupport.assertEquals("FunTime", cm.getActiveConfigName(), "read-only preset did not silently fork");
                TestSupport.assertFalse(cm.configExists("FunTime Custom"), "FunTime Custom was NOT silently created");
                TestSupport.assertTrue(tracker.isDirty(), "FunTime stays dirty with edits in memory + recovery");

                // meta & recovery files must stay outside configs/
                List<String> listed = cm.listConfigs();
                TestSupport.assertFalse(listed.contains("config_meta"), "config_meta not in listConfigs");
                TestSupport.assertFalse(listed.contains("_recovery"), "_recovery not in listConfigs");
                TestSupport.assertTrue(Files.exists(gameDir.resolve("opticumeclient").resolve("config_meta.json")),
                        "config_meta.json stored in opticumeclient/");
            });
        });

        TestSupport.test("ConfigRecoveryManager rotates snapshots, survives restart without overwriting source, and clears on save", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                Module velocity = ModuleManager.getInstance().getModule(VelocityModule.class);
                TestSupport.assertNotNull(velocity, "Velocity present");

                velocity.setEnabled(false);
                TestSupport.assertTrue(cm.saveConfig("RaidProfile"), "saved RaidProfile");
                Path raidPath = gameDir.resolve("opticumeclient").resolve("configs").resolve("RaidProfile.json");
                String originalRaidJson = Files.readString(raidPath, StandardCharsets.UTF_8);

                // First mutation -> _recovery.json
                velocity.setEnabled(true);
                TestSupport.assertTrue(ConfigRecoveryManager.getInstance().captureIfDirty("test1"), "first recovery snapshot written");
                Path recFile = ConfigRecoveryManager.getInstance().getRecoveryFile().toPath();
                Path prevFile = ConfigRecoveryManager.getInstance().getPrevRecoveryFile().toPath();
                TestSupport.assertTrue(Files.exists(recFile), "_recovery.json exists");

                // Second mutation -> rotates first snapshot to _recovery.prev.json
                Module fullbright = ModuleManager.getInstance().getModule(FullbrightModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright present");
                fullbright.setEnabled(!fullbright.isEnabled());
                TestSupport.assertTrue(ConfigRecoveryManager.getInstance().captureIfDirty("test2"), "second recovery snapshot written");
                TestSupport.assertTrue(Files.exists(prevFile), "_recovery.prev.json created by rotation");

                // Simulate client restart: reset singletons and re-init
                cm.setAutoLoadConfig("RaidProfile");
                cm.resetForTests();
                cm.init();

                ConfigRecoveryManager rm = ConfigRecoveryManager.getInstance();
                TestSupport.assertTrue(rm.hasPendingRecovery(), "pending recovery detected on startup");
                TestSupport.assertEquals("RaidProfile", rm.getPendingSourceConfig(), "recovery source matches RaidProfile");
                TestSupport.assertEquals(originalRaidJson, Files.readString(raidPath, StandardCharsets.UTF_8),
                        "startup did NOT overwrite RaidProfile.json");
                TestSupport.assertFalse(velocity.isEnabled(), "disk RaidProfile loaded clean before user accepts recovery");

                // Restore into memory -> dirty=true, source file untouched
                TestSupport.assertTrue(rm.restoreRecovery(), "restoreRecovery succeeds");
                TestSupport.assertFalse(rm.hasPendingRecovery(), "pending banner cleared after restore");
                TestSupport.assertTrue(velocity.isEnabled(), "recovered Velocity=true in memory");
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "restored recovery keeps dirty=true");
                TestSupport.assertEquals(originalRaidJson, Files.readString(raidPath, StandardCharsets.UTF_8),
                        "restoreRecovery did NOT overwrite RaidProfile.json");

                // Explicit save writes changes and clears _recovery.json
                TestSupport.assertTrue(cm.saveConfig("RaidProfile"), "explicit save writes RaidProfile");
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(), "dirty cleared after explicit save");
                TestSupport.assertFalse(Files.exists(recFile), "_recovery.json cleared after save");
                JsonObject updated = JsonParser.parseString(Files.readString(raidPath, StandardCharsets.UTF_8)).getAsJsonObject();
                TestSupport.assertTrue(updated.getAsJsonObject("modules").getAsJsonObject("Velocity").get("enabled").getAsBoolean(),
                        "RaidProfile.json persisted recovered Velocity=true");
            });
        });

        TestSupport.test("ConfigAutoSaveService respects timers, ServerAutoConfig, and PanicModule", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
                ConfigAutoSaveService service = ConfigAutoSaveService.getInstance();
                Module velocity = ModuleManager.getInstance().getModule(VelocityModule.class);
                TestSupport.assertNotNull(velocity, "Velocity present");

                // Default has AS=ON, interval 10s
                policy.setAutoSaveIntervalSec(10);
                velocity.setEnabled(!velocity.isEnabled());
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "Default dirty");

                service.onClientTickAt(10_000L);
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "initial tick seeds timer without instant write");
                service.onClientTickAt(15_000L);
                TestSupport.assertTrue(ConfigDirtyTracker.getInstance().isDirty(), "does not save before 10s interval");
                service.onClientTickAt(20_500L);
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(), "auto-saves after 10s interval");

                // ServerAutoConfig active -> blocks auto-save into server preset
                ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
                TestSupport.assertEquals("FunTime", sac.onServerJoin("play.funtime.su"), "auto-switched to FunTime");
                TestSupport.assertFalse(cm.canAutoSaveActive(), "canAutoSaveActive is false during ServerAutoConfig");
                sac.onServerDisconnect();

                // PanicModule suppresses dirty tracking & blocks auto-save
                cm.loadConfig("Default");
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(), "Default clean before Panic");
                PanicModule panic = ModuleManager.getInstance().getModule(PanicModule.class);
                TestSupport.assertNotNull(panic, "PanicModule present");
                panic.setEnabled(true);
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(), "PanicModule.onEnable does not mark dirty");
                panic.setEnabled(false);
                TestSupport.assertFalse(ConfigDirtyTracker.getInstance().isDirty(), "PanicModule.onDisable restores cleanly without marking dirty");
            });
        });

        TestSupport.test("WindowLifecycleController handles minimize recovery, ON_RESTORE prompt deduplication, cooldown, and Panic", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ConfigManager cm = ConfigManager.getInstance();
                cm.init();
                TestSupport.assertTrue(cm.saveConfig("ArenaCfg"), "created custom ArenaCfg (AS=OFF)");

                WindowLifecycleController wlc = WindowLifecycleController.getInstance();
                ConfigPolicyStore policy = ConfigPolicyStore.getInstance();
                Module velocity = ModuleManager.getInstance().getModule(VelocityModule.class);
                TestSupport.assertNotNull(velocity, "Velocity present");

                // Clean config -> no prompt on minimize
                wlc.handleWindowDeactivated(true, 10_000L);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "clean config does not arm pendingPrompt");

                // Dirty custom config -> writes recovery & sets pendingPrompt
                velocity.setEnabled(!velocity.isEnabled());
                wlc.handleWindowDeactivated(true, 10_000L);
                TestSupport.assertTrue(wlc.isPendingPrompt(), "dirty AS=OFF config arms pendingPrompt on minimize");
                TestSupport.assertTrue(Files.exists(ConfigRecoveryManager.getInstance().getRecoveryFile().toPath()),
                        "minimize immediately writes _recovery.json");

                // Clear and test deduplication on identical dirtyRevision
                wlc.onWindowIconifiedChanged(false); // dispatches or clears pendingPrompt cleanly
                TestSupport.assertFalse(wlc.isPendingPrompt(), "restore clears pendingPrompt");
                wlc.handleWindowDeactivated(true, 20_000L);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "same dirtyRevision does not re-prompt");

                // New mutation within cooldown (< 1500ms) is throttled, then fires after 1500ms
                Module fullbright = ModuleManager.getInstance().getModule(FullbrightModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright present");
                wlc.resetForTests();
                wlc.handleWindowDeactivated(true, 40_000L);
                TestSupport.assertTrue(wlc.isPendingPrompt(), "initial prompt arms");
                fullbright.setEnabled(!fullbright.isEnabled()); // new revision while remaining dirty
                wlc.clearPendingPrompt();
                wlc.handleWindowDeactivated(true, 40_500L);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "1500ms cooldown blocks rapid re-prompt");
                wlc.handleWindowDeactivated(true, 42_000L);
                TestSupport.assertTrue(wlc.isPendingPrompt(), "prompt arms again after cooldown with new revision");

                // Panic clears pending prompt and blocks new prompts
                PanicModule panic = ModuleManager.getInstance().getModule(PanicModule.class);
                TestSupport.assertNotNull(panic, "PanicModule present");
                panic.setEnabled(true);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "PanicModule clears pendingPrompt");
                wlc.handleWindowDeactivated(true, 50_000L);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "PanicModule blocks new prompts");
                panic.setEnabled(false);

                // Minimize mode OFF skips prompt while still capturing recovery
                policy.setMinimizePromptMode(ConfigPolicyStore.MinimizePromptMode.OFF);
                wlc.resetForTests();
                wlc.handleWindowDeactivated(true, 60_000L);
                TestSupport.assertFalse(wlc.isPendingPrompt(), "MinimizePromptMode.OFF does not arm prompt");
            });
        });
    }

    private static <T extends Setting<?>> T findSetting(Module m, Class<T> type) {
        for (Setting<?> s : m.getFlatSettings()) {
            if (type.isInstance(s)) {
                return type.cast(s);
            }
        }
        return null;
    }
}
