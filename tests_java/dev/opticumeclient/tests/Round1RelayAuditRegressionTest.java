package dev.opticumeclient.tests;

import dev.opticumeclient.client.modules.combat.CrystalDamageUtil;
import dev.opticumeclient.client.modules.combat.TriggerBotModule;
import dev.opticumeclient.client.util.InventoryUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Round1RelayAuditRegressionTest {
    private Round1RelayAuditRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("InventoryUtil.isInventoryMenuStateActive handles menu match and cursor state without recursion", () -> {
            Object invMenu = new Object();
            Object chestMenu = new Object();

            TestSupport.assertTrue(
                    InventoryUtil.isInventoryMenuStateActive(invMenu, invMenu, true, true),
                    "matching menu with empty cursor passes");
            TestSupport.assertFalse(
                    InventoryUtil.isInventoryMenuStateActive(invMenu, invMenu, false, true),
                    "matching menu with non-empty cursor fails when required");
            TestSupport.assertTrue(
                    InventoryUtil.isInventoryMenuStateActive(invMenu, invMenu, false, false),
                    "matching menu with non-empty cursor passes when not required");
            TestSupport.assertFalse(
                    InventoryUtil.isInventoryMenuStateActive(chestMenu, invMenu, true, false),
                    "different containerMenu returns false");
            TestSupport.assertFalse(
                    InventoryUtil.isInventoryMenuStateActive(null, null, true, false),
                    "null inventoryMenu returns false");
        });

        TestSupport.test("CrystalDamageUtil.getSeenPercent safely handles NaN and huge AABBs without hang", () -> {
            Vec3 origin = new Vec3(0.0, 0.0, 0.0);

            // NaN AABB
            AABB nanBox = new AABB(Double.NaN, 0.0, 0.0, 1.0, 1.0, 1.0);
            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(nanBox, origin, (a, b) -> true), 1e-9,
                    "NaN AABB must return 0.0");

            // Huge AABB -> dx underflows to 0.0 -> would hang forever without dx <= 0 check
            AABB hugeBox = new AABB(0.0, 0.0, 0.0, 1e308, 1.0, 1.0);
            TestSupport.assertNear(0.0, CrystalDamageUtil.getSeenPercent(hugeBox, origin, (a, b) -> true), 1e-9,
                    "huge AABB with dx == 0.0 must return 0.0 without infinite loop");
        });

        TestSupport.test("TriggerBotModule.onTick safely returns when Minecraft world/player context is absent", () -> {
            TriggerBotModule tb = new TriggerBotModule();
            tb.setEnabled(true);
            tb.onTick();
            TestSupport.assertTrue(tb.isEnabled(), "TriggerBot remains enabled after safe null-context tick");
        });
    }
}
