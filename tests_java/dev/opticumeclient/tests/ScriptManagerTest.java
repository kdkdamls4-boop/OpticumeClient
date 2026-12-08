package dev.opticumeclient.tests;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.movement.SprintModule;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.modules.visuals.FullbrightModule;
import dev.opticumeclient.client.script.ScriptManager;
import dev.opticumeclient.client.script.ScriptManager.ChatMatchMode;
import dev.opticumeclient.client.script.ScriptManager.EventContext;
import dev.opticumeclient.client.script.ScriptManager.LoadedScript;
import dev.opticumeclient.client.script.ScriptManager.ParseResult;
import dev.opticumeclient.client.script.ScriptManager.ScriptRule;
import dev.opticumeclient.client.script.ScriptManager.TriggerType;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class ScriptManagerTest {
    private ScriptManagerTest() {
    }

    public static void runAll() {
        TestSupport.test("stripFormattingCodes strips legacy and hex color sequences", () -> {
            String raw = "§aHello §x§1§2§3§4§5§6World§r!";
            TestSupport.assertEquals("Hello World!", ScriptManager.stripFormattingCodes(raw), "stripped colors");
            TestSupport.assertEquals("", ScriptManager.stripFormattingCodes(null), "null returns empty");
        });

        TestSupport.test("parseRulesWithErrors parses .oc 2.0 triggers, regex escapes, and reports syntax errors", () -> {
            String validSrc = """
                    # comment line
                    every 40 if hp < 10 -> toast Low HP|HP: {hp}
                    on_totem_pop if enemy -> toast Totem|{target}
                    on_hurt cooldown 15 if hurt > 2 -> notify Hurt {damage_source}
                    on_kill cooldown 5 if target Steve -> cmd help
                    on_chat contains "reward claimed" cooldown 10 -> notify Got {message}
                    on_chat regex "\\\\d+ coins" -> toast Coins|{message}
                    """;
            ParseResult ok = ScriptManager.parseRulesWithErrors(validSrc);
            TestSupport.assertEquals(0, ok.errors().size(), "no parse errors expected: " + ok.errors());
            TestSupport.assertEquals(6, ok.rules().size(), "6 rules parsed");

            ScriptRule tickRule = ok.rules().get(0);
            TestSupport.assertEquals(TriggerType.TICK, tickRule.trigger(), "TICK trigger");
            TestSupport.assertEquals(40, tickRule.intervalTicks(), "interval 40");

            ScriptRule totemRule = ok.rules().get(1);
            TestSupport.assertEquals(TriggerType.ON_TOTEM_POP, totemRule.trigger(), "ON_TOTEM_POP");

            ScriptRule hurtRule = ok.rules().get(2);
            TestSupport.assertEquals(TriggerType.ON_HURT, hurtRule.trigger(), "ON_HURT");
            TestSupport.assertEquals(15, hurtRule.cooldownTicks(), "ON_HURT cooldown 15");

            ScriptRule killRule = ok.rules().get(3);
            TestSupport.assertEquals(TriggerType.ON_KILL, killRule.trigger(), "ON_KILL");

            ScriptRule chatContains = ok.rules().get(4);
            TestSupport.assertEquals(TriggerType.ON_CHAT, chatContains.trigger(), "ON_CHAT");
            TestSupport.assertEquals(ChatMatchMode.CONTAINS, chatContains.chatMatchMode(), "CONTAINS");
            TestSupport.assertEquals("reward claimed", chatContains.chatPattern(), "quoted pattern unquoted");

            ScriptRule chatRegex = ok.rules().get(5);
            TestSupport.assertEquals(ChatMatchMode.REGEX, chatRegex.chatMatchMode(), "REGEX");
            TestSupport.assertTrue(chatRegex.compiledChatPattern().matcher("Found 150 coins!").find(),
                    "compiled regex with escaped backslash matches");

            String invalidSrc = """
                    missing arrow line
                    every 10 ->
                    on_unknown -> notify hi
                    every 0 -> notify bad
                    on_chat regex "[unclosed" -> notify bad
                    on_hurt cooldown abc -> notify bad
                    on_hurt if boguscond -> notify bad
                    """;
            ParseResult bad = ScriptManager.parseRulesWithErrors(invalidSrc);
            TestSupport.assertEquals(0, bad.rules().size(), "no invalid rules accepted");
            TestSupport.assertEquals(7, bad.errors().size(), "all 7 invalid lines reported: " + bad.errors());
        });

        TestSupport.test("evaluateTrigger filters chat modes, self/enemy pops, target substring, hp, and modules", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ModuleManager mm = ModuleManager.getInstance();
                Module sprint = mm.getModule(SprintModule.class);
                TestSupport.assertNotNull(sprint, "Sprint registered");
                boolean origSprint = sprint.isEnabled();
                try {
                    ParseResult res = ScriptManager.parseRulesWithErrors("""
                            on_chat regex "^Win: \\\\d+" -> notify win
                            on_totem_pop if enemy -> notify pop
                            on_totem_pop if self -> notify selfpop
                            on_kill if target Alex -> notify kill
                            on_hurt if hp < 12 -> notify low
                            on_hurt if on Sprint -> notify sprinting
                            """);
                    TestSupport.assertEquals(0, res.errors().size(), "valid conditions");

                    ScriptRule chatRule = res.rules().get(0);
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            chatRule, TriggerType.ON_CHAT, new EventContext("", "Win: 42", "", false, 20f), null),
                            "regex matches Win: 42");
                    TestSupport.assertFalse(ScriptManager.evaluateTrigger(
                            chatRule, TriggerType.ON_CHAT, new EventContext("", "Lose: 42", "", false, 20f), null),
                            "regex rejects Lose: 42");

                    ScriptRule enemyPop = res.rules().get(1);
                    ScriptRule selfPop = res.rules().get(2);
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            enemyPop, TriggerType.ON_TOTEM_POP, new EventContext("Enemy1", "", "", false, 20f), null),
                            "enemy pop matches enemy");
                    TestSupport.assertFalse(ScriptManager.evaluateTrigger(
                            enemyPop, TriggerType.ON_TOTEM_POP, new EventContext("Me", "", "", true, 20f), null),
                            "self pop does not match enemy");
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            selfPop, TriggerType.ON_TOTEM_POP, new EventContext("Me", "", "", true, 20f), null),
                            "self pop matches self");

                    ScriptRule killAlex = res.rules().get(3);
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            killAlex, TriggerType.ON_KILL, new EventContext("alex_pvp", "", "", false, 20f), null),
                            "target substring case-insensitive match");

                    ScriptRule hpLow = res.rules().get(4);
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            hpLow, TriggerType.ON_HURT, new EventContext("", "", "fall", false, 8.5f), null),
                            "hp 8.5 < 12");
                    TestSupport.assertFalse(ScriptManager.evaluateTrigger(
                            hpLow, TriggerType.ON_HURT, new EventContext("", "", "fall", false, 16.0f), null),
                            "hp 16.0 !< 12");

                    sprint.setEnabled(true);
                    TestSupport.assertTrue(ScriptManager.evaluateTrigger(
                            res.rules().get(5), TriggerType.ON_HURT, EventContext.EMPTY, null),
                            "on Sprint true when Sprint enabled");
                    sprint.setEnabled(false);
                    TestSupport.assertFalse(ScriptManager.evaluateTrigger(
                            res.rules().get(5), TriggerType.ON_HURT, EventContext.EMPTY, null),
                            "on Sprint false when Sprint disabled");
                } finally {
                    sprint.setEnabled(origSprint);
                }
            });
        });

        TestSupport.test("runtime .oc 2.0 dispatch, cooldowns, module actions, persistence, and Panic block", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                ModuleManager mm = ModuleManager.getInstance();
                FullbrightModule fullbright = mm.getModule(FullbrightModule.class);
                PanicModule panic = mm.getModule(PanicModule.class);
                TestSupport.assertNotNull(fullbright, "Fullbright registered");
                TestSupport.assertNotNull(panic, "Panic registered");
                boolean origFb = fullbright.isEnabled();
                try {
                    ScriptManager sm = ScriptManager.getInstance();
                    File dir = sm.getScriptsDir();
                    File testScript = new File(dir, "combat_react.oc");
                    String content = """
                            on_chat contains "trigger_fb" cooldown 10 -> disable Fullbright; toast Alert|Got {message}
                            on_kill -> enable Fullbright
                            """;
                    Files.writeString(testScript.toPath(), content, StandardCharsets.UTF_8);
                    sm.reload();

                    LoadedScript loaded = sm.getScripts().stream()
                            .filter(s -> "combat_react".equalsIgnoreCase(s.name))
                            .findFirst()
                            .orElse(null);
                    TestSupport.assertNotNull(loaded, "combat_react script loaded");
                    TestSupport.assertTrue(loaded.enabled, "script enabled by default");

                    fullbright.setEnabled(true);
                    HudAlertBus.getInstance().clear();
                    sm.setTickCounterForTests(100L);

                    // First ON_CHAT trigger executes disable + toast
                    sm.dispatchEventForTests(TriggerType.ON_CHAT,
                            new EventContext("", "server trigger_fb now", "", false, 20.0f));
                    TestSupport.assertFalse(fullbright.isEnabled(), "disable action turned Fullbright off");
                    TestSupport.assertEquals(1L, loaded.triggerCount, "triggerCount == 1");
                    TestSupport.assertNotNull(HudAlertBus.getInstance().getLatestActiveAlert(), "toast pushed alert");
                    TestSupport.assertEquals("Got server trigger_fb now",
                            HudAlertBus.getInstance().getLatestActiveAlert().customSubtitle, "placeholder formatted");

                    // Cooldown check: only 5 ticks later -> blocked (cooldown = 10)
                    fullbright.setEnabled(true);
                    sm.advanceTicksForTests(5L);
                    sm.dispatchEventForTests(TriggerType.ON_CHAT,
                            new EventContext("", "trigger_fb", "", false, 20.0f));
                    TestSupport.assertTrue(fullbright.isEnabled(), "cooldown blocks premature re-trigger");
                    TestSupport.assertEquals(1L, loaded.triggerCount, "triggerCount unchanged during cooldown");

                    // Advance past cooldown -> triggers again
                    sm.advanceTicksForTests(6L);
                    sm.dispatchEventForTests(TriggerType.ON_CHAT,
                            new EventContext("", "trigger_fb", "", false, 20.0f));
                    TestSupport.assertFalse(fullbright.isEnabled(), "fires after cooldown expires");
                    TestSupport.assertEquals(2L, loaded.triggerCount, "triggerCount == 2");

                    // Panic mode blocks event execution
                    panic.setEnabled(true);
                    sm.dispatchEventForTests(TriggerType.ON_KILL, new EventContext("Enemy", "", "", false, 20.0f));
                    TestSupport.assertFalse(fullbright.isEnabled(), "Panic suppresses script actions");
                    panic.setEnabled(false);

                    // on_kill works once Panic is off
                    fullbright.setEnabled(false);
                    sm.dispatchEventForTests(TriggerType.ON_KILL, new EventContext("Enemy", "", "", false, 20.0f));
                    TestSupport.assertTrue(fullbright.isEnabled(), "on_kill re-enables Fullbright");

                    // Persistent disable across reload / resetForTests
                    TestSupport.assertTrue(sm.setScriptEnabled("combat_react", false), "disable persisted");
                    sm.resetForTests();
                    LoadedScript afterRestart = sm.getScripts().stream()
                            .filter(s -> "combat_react".equalsIgnoreCase(s.name))
                            .findFirst()
                            .orElse(null);
                    TestSupport.assertNotNull(afterRestart, "script found after reload");
                    TestSupport.assertFalse(afterRestart.enabled, "disabled state persisted in scripts_state.json");

                    // Template creation & deletion
                    String created = sm.createTemplateScript("nightly_test");
                    TestSupport.assertEquals("nightly_test", created, "template created");
                    TestSupport.assertTrue(sm.deleteScript("nightly_test"), "template deleted");
                } finally {
                    if (panic.isEnabled()) panic.setEnabled(false);
                    fullbright.setEnabled(origFb);
                }
            });
        });
    }
}
