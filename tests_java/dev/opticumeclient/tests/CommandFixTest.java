package dev.opticumeclient.tests;

import dev.opticumeclient.client.command.CommandDataStore;
import dev.opticumeclient.client.command.CommandFix;

public final class CommandFixTest {
    private CommandFixTest() {
    }

    public static void runAll() {
        TestSupport.test("translateRuToEn converts dot commands and mixed case", () -> {
            TestSupport.assertEquals(".help", CommandFix.translateRuToEn(".рудз"), ".рудз should become .help");
            TestSupport.assertEquals(".help", CommandFix.translateRuToEn("юрудз"), "юрудз should become .help");
            TestSupport.assertEquals(".Help 123!", CommandFix.translateRuToEn(".Рудз 123!"), "mixed case + punctuation");
            TestSupport.assertNull(CommandFix.translateRuToEn(null), "null passthrough");
            TestSupport.assertEquals("", CommandFix.translateRuToEn(""), "empty passthrough");
        });

        TestSupport.test("translateEnToRu reverses ASCII QWERTY to Russian layout", () -> {
            String sample = "qwertyuiopasdfghjklzxcvbnmQWERTY";
            String ru = CommandFix.translateEnToRu(sample);
            TestSupport.assertEquals(sample, CommandFix.translateRuToEn(ru), "roundtrip EN -> RU -> EN");
            TestSupport.assertEquals("юрудз", CommandFix.translateEnToRu(".help"), ".help -> юрудз");
            TestSupport.assertNull(CommandFix.translateEnToRu(null), "null passthrough");
        });

        TestSupport.test("matchesSearch handles direct, layout transliteration, and Russian synonyms", () -> {
            TestSupport.assertTrue(CommandFix.matchesSearch("", "anything"), "empty query matches all");
            TestSupport.assertFalse(CommandFix.matchesSearch("aura", null), "null target returns false");
            TestSupport.assertFalse(CommandFix.matchesSearch("aura", ""), "empty target returns false");

            TestSupport.assertTrue(CommandFix.matchesSearch("aura", "opticumeaura"), "direct substring");
            TestSupport.assertTrue(CommandFix.matchesSearch("фгкф", "opticumeaura"), "RU-typed EN matches aura");
            TestSupport.assertTrue(CommandFix.matchesSearch("рудз", "рудз"), "direct RU");
            TestSupport.assertTrue(CommandFix.matchesSearch("help", "рудз"), "EN-typed RU matches RU target");

            TestSupport.assertTrue(CommandFix.matchesSearch("аура", "opticumeaura"), "synonym аура -> opticumeaura");
            TestSupport.assertTrue(CommandFix.matchesSearch("тотем", "autototem"), "synonym тотем -> autototem");
            TestSupport.assertTrue(CommandFix.matchesSearch("кристалл", "autocrystal"), "synonym кристалл -> autocrystal");
            TestSupport.assertTrue(CommandFix.matchesSearch("шалкер", "shulkerpreview"), "synonym шалкер -> shulkerpreview");
            TestSupport.assertTrue(CommandFix.matchesSearch("обс", "capturebypass"), "synonym обс -> capturebypass");

            TestSupport.assertFalse(CommandFix.matchesSearch("zzzznotfound", "opticumeaura"), "mismatch returns false");
        });

        TestSupport.test("CommandDataStore increments blockEspVersion monotonically on mutations only", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                CommandDataStore store = CommandDataStore.getInstance();
                long v0 = store.getBlockEspVersion();
                TestSupport.assertTrue(store.addBlockEspId("diamond_ore"), "add diamond_ore succeeds");
                long v1 = store.getBlockEspVersion();
                TestSupport.assertTrue(v1 > v0, "version incremented after add");

                TestSupport.assertFalse(store.addBlockEspId("minecraft:diamond_ore"), "duplicate normalized id ignored");
                TestSupport.assertEquals(v1, store.getBlockEspVersion(), "version unchanged on duplicate add");

                TestSupport.assertFalse(store.removeBlockEspId("emerald_ore"), "removing missing id returns false");
                TestSupport.assertEquals(v1, store.getBlockEspVersion(), "version unchanged on missing remove");

                TestSupport.assertTrue(store.removeBlockEspId("diamond_ore"), "remove diamond_ore succeeds");
                long v2 = store.getBlockEspVersion();
                TestSupport.assertTrue(v2 > v1, "version incremented after remove");

                TestSupport.assertEquals(0, store.clearBlockEspIds(), "clear empty returns 0");
                TestSupport.assertEquals(v2, store.getBlockEspVersion(), "version unchanged on empty clear");

                TestSupport.assertTrue(store.addBlockEspId("ancient_debris"), "add ancient_debris succeeds");
                long v3 = store.getBlockEspVersion();
                TestSupport.assertEquals(1, store.clearBlockEspIds(), "clear non-empty removes 1");
                TestSupport.assertTrue(store.getBlockEspVersion() > v3, "version incremented after clear");
            });
        });
    }
}
