package dev.opticumeclient.tests;

import dev.opticumeclient.client.hud.KeystrokesHud;

public final class Round3RelayAuditRegressionTest {
    private Round3RelayAuditRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("KeystrokesHud.recordLeftClick/recordRightClick caps click history to prevent unbounded growth", () -> {
            for (int i = 0; i < 320; i++) {
                KeystrokesHud.recordLeftClick();
                KeystrokesHud.recordRightClick();
            }
            int left = KeystrokesHud.getLeftCps();
            int right = KeystrokesHud.getRightCps();
            TestSupport.assertTrue(left > 0 && left <= 256, "left CPS history must be bounded <= 256, got " + left);
            TestSupport.assertTrue(right > 0 && right <= 256, "right CPS history must be bounded <= 256, got " + right);
        });
    }
}
