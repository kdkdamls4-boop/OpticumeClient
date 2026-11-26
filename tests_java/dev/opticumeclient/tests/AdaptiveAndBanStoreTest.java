package dev.opticumeclient.tests;

import dev.opticumeclient.client.modules.optimization.AdaptiveVisualsController;
import dev.opticumeclient.client.services.auth.BanTrackerStore;

public final class AdaptiveAndBanStoreTest {
    private AdaptiveAndBanStoreTest() {
    }

    public static void runAll() {
        TestSupport.test("AdaptiveVisualsController escalates tiers under low FPS and recovers smoothly", () -> {
            AdaptiveVisualsController av = AdaptiveVisualsController.getInstance();
            av.configure(false, 60, AdaptiveVisualsController.PROFILE_BALANCED);
            av.reset();
            try {
                av.configure(true, 60, AdaptiveVisualsController.PROFILE_BALANCED);
                TestSupport.assertEquals(0, av.getTier(), "starts at Tier 0");
                TestSupport.assertEquals(Integer.MAX_VALUE, av.getBlurPassesCap(), "Tier 0 uncapped blur");

                // 40ms frames (~25 FPS) for > 2s step up Tier 0 -> 1 -> 2 -> 3
                for (int t = 1; t <= 3; t++) {
                    for (int i = 0; i < 70; i++) {
                        av.recordFrameDeltaNs(40_000_000L);
                    }
                    TestSupport.assertEquals(t, av.getTier(), "low FPS steps to Tier " + t);
                }

                TestSupport.assertTrue(av.getBlurPassesCap() <= 1, "Tier 3 caps blur passes to 1");
                TestSupport.assertFalse(av.allowFogBlur(), "Balanced Tier 3 disables fog blur");
                TestSupport.assertEquals(0, av.getMotionBlurSamplesCap(), "Balanced Tier 3 disables motion blur");
                TestSupport.assertTrue(av.getParticleBudgetMultiplier() < 0.5f, "Tier 3 reduces particle budget");

                // 10ms frames (100 FPS) for > 5s step back down Tier 3 -> 2 -> 1 -> 0
                for (int i = 0; i < 1600; i++) {
                    av.recordFrameDeltaNs(10_000_000L);
                }
                TestSupport.assertEquals(0, av.getTier(), "high FPS recovers to Tier 0");

                // Profile comparison at Tier 2
                av.configure(true, 60, AdaptiveVisualsController.PROFILE_GENTLE);
                for (int i = 0; i < 130; i++) av.recordFrameDeltaNs(40_000_000L);
                TestSupport.assertTrue(av.allowFogBlur(), "Gentle profile retains fog blur at Tier 2");
                TestSupport.assertTrue(av.getParticleBudgetMultiplier() > 0.5f, "Gentle retains higher particle budget");

                av.configure(true, 60, AdaptiveVisualsController.PROFILE_AGGRESSIVE);
                TestSupport.assertFalse(av.allowFogBlur(), "Aggressive profile disables fog blur at Tier 2");

                av.configure(false, 60, AdaptiveVisualsController.PROFILE_BALANCED);
                TestSupport.assertEquals(0, av.getTier(), "disabling resets tier to 0");
            } finally {
                av.configure(false, 60, AdaptiveVisualsController.PROFILE_BALANCED);
                av.reset();
            }
        });

        TestSupport.test("BanTrackerStore detects RU/EN ban disconnects and persists across reloads", () -> {
            TestSupport.withTempGameDir(gameDir -> {
                BanTrackerStore store = BanTrackerStore.getInstance();
                TestSupport.assertTrue(BanTrackerStore.isBanDisconnectReason("You are permanently banned from this server"),
                        "EN banned message");
                TestSupport.assertTrue(BanTrackerStore.isBanDisconnectReason("Вы были забанены античитом FunTime"),
                        "RU забанены message");
                TestSupport.assertTrue(BanTrackerStore.isBanDisconnectReason("Your account has been blacklisted"),
                        "EN blacklisted message");
                TestSupport.assertFalse(BanTrackerStore.isBanDisconnectReason("Connection timed out: no further information"),
                        "normal timeout is not a ban");
                TestSupport.assertFalse(BanTrackerStore.isBanDisconnectReason("Банда игроков вышла с сервера"),
                        "unrelated RU word should not trigger word-boundary pattern");

                store.markBan("TestPlayer_1", "mc.funtime.su", "Anticheat Ban");
                TestSupport.assertTrue(store.isBanned("testplayer_1"), "case-insensitive lookup");
                TestSupport.assertNotNull(store.getBan("TestPlayer_1"), "entry exists");

                // Reload from disk in same temp gameDir
                store.resetForTests();
                BanTrackerStore.BanEntry reloaded = store.getBan("TestPlayer_1");
                TestSupport.assertNotNull(reloaded, "ban persists on disk across reload");
                TestSupport.assertEquals("mc.funtime.su", reloaded.server(), "server preserved");
                TestSupport.assertEquals("Anticheat Ban", reloaded.reason(), "reason preserved");

                store.clearBan("TestPlayer_1");
                TestSupport.assertFalse(store.isBanned("TestPlayer_1"), "clearBan removes entry");

                store.toggleManualBan("AltUser");
                TestSupport.assertTrue(store.isBanned("AltUser"), "toggleManualBan enables ban");
                store.toggleManualBan("AltUser");
                TestSupport.assertFalse(store.isBanned("AltUser"), "toggleManualBan clears ban");
            });
        });
    }
}
