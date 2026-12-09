package dev.opticumeclient.tests;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.bots.SessionState;
import dev.opticumeclient.client.config.ConfigSerializer;
import dev.opticumeclient.client.modules.movement.JesusModule;
import dev.opticumeclient.client.ui.menu.OpticumeAltScreen;
import dev.opticumeclient.client.util.InventoryUtil;

import java.util.List;

public final class SingleAuditRegressionTest {
    private SingleAuditRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("ConfigSerializer.tryGetFiniteFloat ignores null, non-numeric, and non-finite JSON values", () -> {
            JsonObject obj = new JsonObject();
            obj.addProperty("x", 123.5f);
            obj.addProperty("y", 42);
            obj.add("nullField", JsonNull.INSTANCE);
            obj.addProperty("strField", "12.5");
            obj.addProperty("boolField", true);
            obj.add("objField", new JsonObject());
            obj.add("arrField", new JsonArray());
            obj.add("nanStr", new JsonPrimitive("NaN"));

            TestSupport.assertNear(123.5, ConfigSerializer.tryGetFiniteFloat(obj, "x"), 1e-4, "float field");
            TestSupport.assertNear(42.0, ConfigSerializer.tryGetFiniteFloat(obj, "y"), 1e-4, "int field");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "nullField"), "JsonNull returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "strField"), "string returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "boolField"), "boolean returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "objField"), "JsonObject returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "arrField"), "JsonArray returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "nanStr"), "non-number primitive returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(obj, "missing"), "missing key returns null");
            TestSupport.assertNull(ConfigSerializer.tryGetFiniteFloat(null, "x"), "null object returns null");
        });

        TestSupport.test("OpticumeAltScreen.parseValidEntryNames tolerates JsonNull and malformed field types", () -> {
            JsonArray arr = new JsonArray();
            arr.add(JsonNull.INSTANCE);

            JsonObject validRegular = new JsonObject();
            validRegular.addProperty("name", "PlayerOne");
            validRegular.addProperty("favorite", false);
            validRegular.addProperty("date", "01.01.2026");
            arr.add(validRegular);

            JsonObject nullFieldsValidName = new JsonObject();
            nullFieldsValidName.addProperty("name", "Fav_Player");
            nullFieldsValidName.add("favorite", new JsonPrimitive(true));
            nullFieldsValidName.add("date", JsonNull.INSTANCE);
            nullFieldsValidName.add("msa", JsonNull.INSTANCE);
            nullFieldsValidName.add("uuid", JsonNull.INSTANCE);
            arr.add(nullFieldsValidName);

            JsonObject nullName = new JsonObject();
            nullName.add("name", JsonNull.INSTANCE);
            nullName.addProperty("favorite", true);
            arr.add(nullName);

            JsonObject objectFields = new JsonObject();
            objectFields.add("name", new JsonObject());
            objectFields.add("favorite", new JsonArray());
            arr.add(objectFields);

            List<String> names = OpticumeAltScreen.parseValidEntryNames(arr);
            TestSupport.assertEquals(2, names.size(), "only valid entries kept");
            TestSupport.assertEquals("Fav_Player", names.get(0), "favorite entry sorted first");
            TestSupport.assertEquals("PlayerOne", names.get(1), "regular entry kept second");
        });

        TestSupport.test("BotSession.disconnect moves CONNECTING session to DISCONNECTED atomically and cleans up", () -> {
            BotSession session = new BotSession("Bot_Test");
            session.setState(SessionState.CONNECTING);
            session.setPacketProcessor(BotSession.getClosedProcessor());

            session.disconnect();
            TestSupport.assertEquals(SessionState.DISCONNECTED, session.getState(), "state transitioned to DISCONNECTED");
            TestSupport.assertNull(session.getConnection(), "connection cleared");
            TestSupport.assertNull(session.getPacketProcessor(), "packetProcessor cleared");

            // Idempotent repeat disconnect must not throw
            session.disconnect();
            TestSupport.assertEquals(SessionState.DISCONNECTED, session.getState(), "state remains DISCONNECTED");
        });

        TestSupport.test("InventoryUtil.isInventoryMenuActive safely rejects null Minecraft context", () -> {
            TestSupport.assertFalse(InventoryUtil.isInventoryMenuActive(null, false), "null mc without cursor check");
            TestSupport.assertFalse(InventoryUtil.isInventoryMenuActive(null, true), "null mc with cursor check");
        });

        TestSupport.test("JesusModule.shouldSolidifyFluid rejects null level/context/fluid safely", () -> {
            JesusModule jesus = new JesusModule();
            jesus.setEnabled(true);
            TestSupport.assertFalse(jesus.shouldSolidifyFluid(null, null, null, null), "null arguments return false");
        });
    }
}
