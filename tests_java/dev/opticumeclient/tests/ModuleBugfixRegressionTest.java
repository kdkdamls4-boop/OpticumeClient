package dev.opticumeclient.tests;

import dev.opticumeclient.client.bots.BotSession;
import dev.opticumeclient.client.combat.RotationManager;
import dev.opticumeclient.client.hud.CustomHotbarHud;
import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.hud.HudManager;
import dev.opticumeclient.client.hud.WatermarkHud;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.BackTrackModule;
import dev.opticumeclient.client.modules.combat.FakeLagModule;
import dev.opticumeclient.client.modules.movement.BlinkModule;
import dev.opticumeclient.client.modules.optimization.OptimizationCoordinator;
import dev.opticumeclient.client.modules.other.AntiCheatDetectModule;
import dev.opticumeclient.client.modules.other.AntiStaffModule;
import dev.opticumeclient.client.modules.other.FastUseModule;
import dev.opticumeclient.client.modules.other.FlagCheckModule;
import dev.opticumeclient.client.modules.other.PacketLoggerModule;
import dev.opticumeclient.client.modules.other.PingSpoofModule;
import dev.opticumeclient.client.modules.visuals.BetterInventoryModule;
import dev.opticumeclient.client.modules.visuals.NoFovModule;
import dev.opticumeclient.client.render.TextureAssets;
import dev.opticumeclient.client.ui.menu.OpticumeButtonStyle;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public final class ModuleBugfixRegressionTest {
    private ModuleBugfixRegressionTest() {
    }

    public static void runAll() {
        TestSupport.test("AntiCheatDetectModule is thread-safe under concurrent Netty/Main calls and detects Grim", () -> {
            HudAlertBus.setSuppressAlerts(true);
            try {
                AntiCheatDetectModule ac = new AntiCheatDetectModule();
                ac.setEnabled(true);
                CountDownLatch start = new CountDownLatch(1);
                AtomicReference<Throwable> failure = new AtomicReference<>();
                List<Thread> threads = new ArrayList<>();

                for (int t = 0; t < 4; t++) {
                    final int tid = t;
                    threads.add(new Thread(() -> {
                        try {
                            start.await();
                            for (int i = 0; i < 400; i++) {
                                if (tid == 0) {
                                    ac.onPingPacket(-10 - (i % 5));
                                } else if (tid == 1) {
                                    ac.onBrandReceived(i % 2 == 0 ? "GrimAC" : "vanilla");
                                } else if (tid == 2) {
                                    if (i % 15 == 0) ac.onServerReset();
                                } else {
                                    TestSupport.assertNotNull(ac.getDetectedAntiCheat(), "detectedAntiCheat non-null");
                                }
                            }
                        } catch (Throwable ex) {
                            failure.compareAndSet(null, ex);
                        }
                    }));
                }
                threads.forEach(Thread::start);
                start.countDown();
                for (Thread th : threads) {
                    try {
                        th.join(5000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        TestSupport.fail("Interrupted while waiting for worker thread");
                    }
                }
                TestSupport.assertNull(failure.get(), "concurrent AntiCheatDetect calls must not throw");

                ac.onServerReset();
                ac.onPingPacket(-10);
                ac.onPingPacket(-11);
                ac.onPingPacket(-12);
                TestSupport.assertEquals("Grim", ac.getDetectedAntiCheat(), "sequential negative pings detect Grim");
                ac.setEnabled(false);
            } finally {
                HudAlertBus.setSuppressAlerts(false);
            }
        });

        TestSupport.test("FlagCheckModule grace period expires by wall-clock even when disabled", () -> {
            FlagCheckModule fc = new FlagCheckModule();
            fc.setEnabled(false);
            long now = System.currentTimeMillis();
            fc.setWorldResetAtMsForTest(now - 500L); // 10 ticks < default 40 ticks (2000 ms)
            TestSupport.assertTrue(fc.isWithinGracePeriod(now), "within grace period at 500 ms");

            fc.setWorldResetAtMsForTest(now - 2500L); // > 40 ticks (2000 ms)
            TestSupport.assertFalse(fc.isWithinGracePeriod(now), "grace period expired at 2500 ms without onTick()");
        });

        TestSupport.test("AntiStaffModule triggers STAFF_NEAR even when staff appears in Tab and near simultaneously", () -> {
            TestSupport.assertEquals(
                    AntiStaffModule.AlertKind.STAFF_NEAR,
                    AntiStaffModule.decideAlert(true, true, true, false),
                    "simultaneous new staff + near must trigger STAFF_NEAR"
            );
            TestSupport.assertEquals(
                    AntiStaffModule.AlertKind.STAFF,
                    AntiStaffModule.decideAlert(true, false, true, false),
                    "new staff far away triggers STAFF"
            );
            TestSupport.assertEquals(
                    AntiStaffModule.AlertKind.STAFF,
                    AntiStaffModule.decideAlert(true, true, false, false),
                    "detectNear=false falls back to STAFF"
            );
            TestSupport.assertEquals(
                    AntiStaffModule.AlertKind.NONE,
                    AntiStaffModule.decideAlert(false, true, true, true),
                    "already known near staff triggers NONE"
            );
        });

        TestSupport.test("FastUseModule uses active RotationManager server yaw/pitch", () -> {
            RotationManager rm = RotationManager.getInstance();
            rm.enableHeadlessForTests(10.0f, 5.0f, 0.5);
            try {
                float[] inactive = FastUseModule.resolvePacketRotation(15.0f, -8.0f);
                TestSupport.assertNear(15.0f, inactive[0], 1e-4, "inactive RM keeps client yaw");
                TestSupport.assertNear(-8.0f, inactive[1], 1e-4, "inactive RM keeps client pitch");

                rm.requestImmediate("TestAura", 125.0f, -32.0f, 80, RotationManager.MoveFixMode.FREE, true);
                TestSupport.assertTrue(rm.isActive(), "RM active");
                float[] active = FastUseModule.resolvePacketRotation(15.0f, -8.0f);
                TestSupport.assertNear(rm.getServerYaw(), active[0], 1e-4, "active RM overrides yaw");
                TestSupport.assertNear(rm.getServerPitch(), active[1], 1e-4, "active RM overrides pitch");
            } finally {
                rm.disableHeadlessForTests();
            }
        });

        TestSupport.test("NoFovModule Static mode honors IgnoreBow=false bow zoom", () -> {
            float fullZoom = NoFovModule.computeStaticBowFov(false, true, 20, 1.0f);
            TestSupport.assertNear(0.85f, fullZoom, 1e-4, "full bow pull zooms to 0.85 in Static mode");

            float halfScale = NoFovModule.computeStaticBowFov(false, true, 20, 0.5f);
            TestSupport.assertNear(0.925f, halfScale, 1e-4, "fovEffectScale=0.5 scales bow zoom");

            float ignored = NoFovModule.computeStaticBowFov(true, true, 20, 1.0f);
            TestSupport.assertNear(1.0f, ignored, 1e-4, "ignoreBow=true returns 1.0f");

            float notBow = NoFovModule.computeStaticBowFov(false, false, 20, 1.0f);
            TestSupport.assertNear(1.0f, notBow, 1e-4, "not using bow returns 1.0f");
        });

        TestSupport.test("WatermarkHud Corner non-drag position update disables Auto Center", () -> {
            WatermarkHud wm = ModuleManager.getInstance().getModule(WatermarkHud.class);
            TestSupport.assertNotNull(wm, "WatermarkHud registered");
            HudManager.DraggableWidget widget = HudManager.getInstance().getWidget("Watermark");
            TestSupport.assertNotNull(widget, "Watermark DraggableWidget registered");

            boolean prevAutoCenter = wm.isAutoCenterEnabled();
            float prevX = widget.getX();
            float prevY = widget.getY();
            try {
                wm.setAutoCenter(true);
                TestSupport.assertTrue(wm.isAutoCenterEnabled(), "autoCenter enabled");
                widget.setPosition(6.0f, 6.0f);
                TestSupport.assertFalse(wm.isAutoCenterEnabled(), "Corner setPosition disables autoCenter even when not dragging");

                wm.setAutoCenter(true);
                TestSupport.assertTrue(wm.isAutoCenterEnabled(), "setAutoCenter(true) re-enables autoCenter");
            } finally {
                widget.setPosition(prevX, prevY);
                wm.setAutoCenter(prevAutoCenter);
            }
        });

        TestSupport.test("BetterInventoryModule animates independently of FPS and cleans up onDisable", () -> {
            BetterInventoryModule bi = new BetterInventoryModule();
            // 2 frames of 0.025s vs 1 frame of 0.050s should advance equally
            float twoFrames = BetterInventoryModule.advanceOpenProgress(0.86f, 0.22f, 0.025f);
            twoFrames = BetterInventoryModule.advanceOpenProgress(twoFrames, 0.22f, 0.025f);
            float oneFrame = BetterInventoryModule.advanceOpenProgress(0.86f, 0.22f, 0.050f);
            TestSupport.assertNear(oneFrame, twoFrames, 1e-5, "dt-based progress is FPS-independent");
            TestSupport.assertTrue(oneFrame > 0.86f && oneFrame <= 1.0f, "progress advances");

            bi.onDisable();
            TestSupport.assertFalse(bi.hasCachedScreenForTest(), "onDisable clears screen reference");
        });

        TestSupport.test("PacketLogger bounded queue and network module onDisconnect safety", () -> {
            PacketLoggerModule pl = new PacketLoggerModule();
            for (int i = 0; i < 600; i++) {
                pl.enqueueFileLine("line-" + i + "\n");
            }
            String first = pl.drainPendingFileLines(10);
            TestSupport.assertTrue(first.contains("line-0") && first.contains("line-9"), "FIFO drain works");
            String rest = pl.drainPendingFileLines(1000);
            TestSupport.assertFalse(rest.contains("line-599"), "queue enforces 512-line cap");

            BlinkModule blink = new BlinkModule();
            FakeLagModule fakeLag = new FakeLagModule();
            BackTrackModule backTrack = new BackTrackModule();
            PingSpoofModule pingSpoof = new PingSpoofModule();

            blink.onDisconnect();
            fakeLag.onDisconnect();
            backTrack.onDisconnect();
            pingSpoof.onDisconnect();
            TestSupport.assertEquals("0", blink.getDisplaySuffix(), "Blink queue empty after disconnect");
        });

        TestSupport.test("BotSession closed PacketProcessor never leaks to main Minecraft processor", () -> {
            BotSession bgSession = new BotSession("bg-bot");
            bgSession.cleanup();
            PacketProcessor resolved = BotSession.resolvePacketProcessor(bgSession, null);
            TestSupport.assertNotNull(resolved, "closed background bot resolves to non-null closed processor");
            TestSupport.assertTrue(resolved == BotSession.getClosedProcessor(), "must return CLOSED_BOT_PROCESSOR");
            TestSupport.assertFalse(resolved.isSameThread(), "closed processor never runs on caller thread");
        });

        TestSupport.test("OptimizationCoordinator tracks nested entity extract depth safely", () -> {
            TestSupport.assertFalse(OptimizationCoordinator.isWorldEntityExtractActive(), "initially inactive");
            OptimizationCoordinator.setWorldEntityExtract(true);
            TestSupport.assertTrue(OptimizationCoordinator.isWorldEntityExtractActive(), "depth 1 active");
            OptimizationCoordinator.setWorldEntityExtract(true);
            TestSupport.assertTrue(OptimizationCoordinator.isWorldEntityExtractActive(), "depth 2 active");
            OptimizationCoordinator.setWorldEntityExtract(false);
            TestSupport.assertTrue(OptimizationCoordinator.isWorldEntityExtractActive(), "still active after inner exit (depth 1)");
            OptimizationCoordinator.setWorldEntityExtract(false);
            TestSupport.assertFalse(OptimizationCoordinator.isWorldEntityExtractActive(), "inactive after outer exit (depth 0)");
            OptimizationCoordinator.setWorldEntityExtract(false);
            TestSupport.assertFalse(OptimizationCoordinator.isWorldEntityExtractActive(), "extra false does not underflow");
            OptimizationCoordinator.setWorldEntityExtract(true);
            TestSupport.assertTrue(OptimizationCoordinator.isWorldEntityExtractActive(), "next true reactivates immediately");
            OptimizationCoordinator.setWorldEntityExtract(false);
        });

        TestSupport.test("BlinkModule never intercepts ServerboundResourcePackPacket", () -> {
            BlinkModule blink = new BlinkModule();
            ServerboundResourcePackPacket rp = new ServerboundResourcePackPacket(
                    UUID.randomUUID(), ServerboundResourcePackPacket.Action.ACCEPTED);
            TestSupport.assertFalse(blink.onOutgoingPacket(null, rp), "resource pack packet must bypass Blink");
        });

        TestSupport.test("BetterInventory pairs pre/post on extractContents and guards matrix pop", () -> {
            try {
                String mixin = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/HandledScreenMixin.java"));
                TestSupport.assertTrue(mixin.contains("@Inject(method = \"extractContents\", at = @At(\"HEAD\"))")
                                && mixin.contains("opticume$renderBetterInventoryPre"),
                        "HandledScreenMixin injects BetterInventory pre on extractContents HEAD");
                TestSupport.assertTrue(mixin.contains("@Inject(method = \"extractContents\", at = @At(\"RETURN\"))")
                                && mixin.contains("opticume$renderBetterInventoryPost"),
                        "HandledScreenMixin injects BetterInventory post on extractContents RETURN");
                int renderStateIdx = mixin.indexOf("@Inject(method = \"extractRenderState\", at = @At(\"TAIL\"))");
                TestSupport.assertTrue(renderStateIdx > 0
                                && !mixin.substring(renderStateIdx).contains("onScreenRenderPost"),
                        "onScreenRenderPost must not sit on extractRenderState TAIL");

                String bi = Files.readString(Path.of("src/main/java/dev/opticumeclient/client/modules/visuals/BetterInventoryModule.java"));
                TestSupport.assertTrue(bi.contains("pushedGraphics") && bi.contains("safePopIfSameFrame"),
                        "BetterInventoryModule tracks pushedGraphics and guards cross-frame popMatrix");
            } catch (IOException e) {
                throw new AssertionError("Failed to read BetterInventory sources: " + e.getMessage(), e);
            }
        });

        TestSupport.test("BetterInventory CustomUI is enabled by default and container mixins are registered", () -> {
            BetterInventoryModule bi = new BetterInventoryModule();
            TestSupport.assertTrue(bi.isCustomUiEnabled(), "CustomUI setting must default to true");
            try {
                String mixinsJson = Files.readString(Path.of("src/main/resources/opticumeclient.mixins.json"));
                TestSupport.assertTrue(mixinsJson.contains("\"CustomContainerUiMixin\""),
                        "CustomContainerUiMixin must be registered in opticumeclient.mixins.json");
                TestSupport.assertTrue(mixinsJson.contains("\"InventoryScreenLabelsMixin\""),
                        "InventoryScreenLabelsMixin must be registered in opticumeclient.mixins.json");
                TestSupport.assertTrue(Files.exists(Path.of("src/main/java/dev/opticumeclient/mixin/CustomContainerUiMixin.java")),
                        "CustomContainerUiMixin.java exists");
                TestSupport.assertTrue(Files.exists(Path.of("src/main/java/dev/opticumeclient/mixin/InventoryScreenLabelsMixin.java")),
                        "InventoryScreenLabelsMixin.java exists");
            } catch (IOException e) {
                throw new AssertionError("Failed to verify CustomUI mixin registration: " + e.getMessage(), e);
            }
        });

        TestSupport.test("Smooth SDF icon resolvers cover slot, pause menu, and language sprites", () -> {
            TestSupport.assertEquals(TextureAssets.SLOT_HELMET_ICON,
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/helmet")),
                    "helmet slot icon mapped");
            TestSupport.assertEquals(TextureAssets.SLOT_CHESTPLATE_ICON,
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/chestplate")),
                    "chestplate slot icon mapped");
            TestSupport.assertEquals(TextureAssets.SLOT_LEGGINGS_ICON,
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/leggings")),
                    "leggings slot icon mapped");
            TestSupport.assertEquals(TextureAssets.SLOT_BOOTS_ICON,
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/boots")),
                    "boots slot icon mapped");
            TestSupport.assertEquals(TextureAssets.SLOT_SHIELD_ICON,
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/shield")),
                    "shield slot icon mapped");
            TestSupport.assertNull(
                    BetterInventoryModule.resolveCustomEmptySlotIcon(Identifier.withDefaultNamespace("container/slot/unknown")),
                    "unknown slot sprite returns null");

            TestSupport.assertEquals(TextureAssets.UI_BUG_ICON,
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("pause_menu/bug")),
                    "pause_menu/bug mapped");
            TestSupport.assertEquals(TextureAssets.UI_FEEDBACK_ICON,
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("pause_menu/social_interactions")),
                    "pause_menu/social_interactions mapped");
            TestSupport.assertEquals(TextureAssets.ICON_FRIENDS,
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("friends/friends")),
                    "friends/friends mapped");
            TestSupport.assertEquals(TextureAssets.UI_REPORT_ICON,
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("pause_menu/player_reporting")),
                    "pause_menu/player_reporting mapped");
            TestSupport.assertEquals(TextureAssets.DESIRE_HUD_GLOBE,
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("icon/language")),
                    "icon/language mapped");
            TestSupport.assertNull(
                    OpticumeButtonStyle.resolveCustomSpriteIcon(Identifier.withDefaultNamespace("icon/unknown")),
                    "unknown sprite returns null");

            try {
                String mixinsJson = Files.readString(Path.of("src/main/resources/opticumeclient.mixins.json"));
                TestSupport.assertTrue(mixinsJson.contains("\"ImageButtonMixin\""),
                        "ImageButtonMixin registered in opticumeclient.mixins.json");
                TestSupport.assertTrue(mixinsJson.contains("\"SpriteIconButtonMixin\""),
                        "SpriteIconButtonMixin registered in opticumeclient.mixins.json");
                TestSupport.assertTrue(Files.exists(Path.of("src/main/java/dev/opticumeclient/mixin/ImageButtonMixin.java")),
                        "ImageButtonMixin.java exists");
                TestSupport.assertTrue(Files.exists(Path.of("src/main/java/dev/opticumeclient/mixin/SpriteIconButtonMixin.java")),
                        "SpriteIconButtonMixin.java exists");
            } catch (IOException e) {
                throw new AssertionError("Failed to verify icon mixin registration: " + e.getMessage(), e);
            }
        });

        TestSupport.test("BetterTab zoom curve, Light-mode hotbar digits, float outlines, and new UI mixins", () -> {
            TestSupport.assertNear(0.90f, BetterInventoryModule.computeBetterTabZoom(0.0f), 1e-4, "zoom starts at 0.90");
            TestSupport.assertNear(1.00f, BetterInventoryModule.computeBetterTabZoom(1.0f), 1e-4, "zoom ends at 1.00");
            TestSupport.assertTrue(BetterInventoryModule.computeBetterTabZoom(0.5f) > 0.97f, "cubic ease-out accelerates early");

            int lightSel = CustomHotbarHud.resolveSlotDigitColor(false, true, true, true, 0xFF6366F1, 0xFFEC4899);
            int lightUnsel = CustomHotbarHud.resolveSlotDigitColor(false, false, true, true, 0xFF6366F1, 0xFFEC4899);
            int lightCorner = CustomHotbarHud.resolveSlotDigitColor(false, false, true, false, 0xFF6366F1, 0xFFEC4899);
            int darkSel = CustomHotbarHud.resolveSlotDigitColor(true, true, true, true, 0xFF6366F1, 0xFFEC4899);
            double lSel = (((lightSel >> 16) & 0xFF) * 0.2126 + ((lightSel >> 8) & 0xFF) * 0.7152 + (lightSel & 0xFF) * 0.0722) / 255.0;
            double lUnsel = (((lightUnsel >> 16) & 0xFF) * 0.2126 + ((lightUnsel >> 8) & 0xFF) * 0.7152 + (lightUnsel & 0xFF) * 0.0722) / 255.0;
            double lCorner = (((lightCorner >> 16) & 0xFF) * 0.2126 + ((lightCorner >> 8) & 0xFF) * 0.7152 + (lightCorner & 0xFF) * 0.0722) / 255.0;
            double dSel = (((darkSel >> 16) & 0xFF) * 0.2126 + ((darkSel >> 8) & 0xFF) * 0.7152 + (darkSel & 0xFF) * 0.0722) / 255.0;
            TestSupport.assertTrue(lSel < 0.35, "Light-mode selected digit uses dark ink");
            TestSupport.assertTrue(lUnsel < 0.25, "Light-mode unselected digit uses dark ink");
            TestSupport.assertTrue(lCorner < 0.25, "Light-mode corner digit uses dark ink");
            TestSupport.assertTrue(dSel > 0.55, "Dark-mode selected digit stays bright");

            try {
                for (String rel : List.of(
                        "src/main/java/dev/opticumeclient/client/modules/visuals/BetterInventoryModule.java",
                        "src/main/java/dev/opticumeclient/client/modules/movement/ScaffoldModule.java",
                        "src/main/java/dev/opticumeclient/client/modules/visuals/ItemEspModule.java")) {
                    String src = Files.readString(Path.of(rel));
                    TestSupport.assertFalse(src.contains("drawRoundedOutline("),
                            rel + " must use drawRoundedOutlineFloat instead of pixelated drawRoundedOutline");
                }
                String mixinsJson = Files.readString(Path.of("src/main/resources/opticumeclient.mixins.json"));
                for (String name : List.of("AbstractSelectionListMixin", "RecipeBookMixin", "RecipeBookTabMixin", "SocialInteractionsScreenMixin")) {
                    TestSupport.assertTrue(mixinsJson.contains("\"" + name + "\""), name + " registered in opticumeclient.mixins.json");
                }
            } catch (IOException e) {
                throw new AssertionError("Failed to verify UI mixin/outline invariants: " + e.getMessage(), e);
            }
        });

        TestSupport.test("Chat, RecipeBook, and Tooltip animations are registered and guarded", () -> {
            try {
                String mixinsJson = Files.readString(Path.of("src/main/resources/opticumeclient.mixins.json"));
                TestSupport.assertTrue(mixinsJson.contains("\"ChatScreenMixin\""), "ChatScreenMixin registered");
                TestSupport.assertTrue(mixinsJson.contains("\"TooltipRenderUtilMixin\""), "TooltipRenderUtilMixin registered");

                String chatScreen = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/ChatScreenMixin.java"));
                TestSupport.assertTrue(chatScreen.contains("opticume$slideChatInputPre") && chatScreen.contains("opticume$slideChatInputPost"),
                        "ChatScreenMixin pairs input bar slide push/pop");

                String chatCompact = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/ChatCompactMixin.java"));
                TestSupport.assertTrue(chatCompact.contains("opticume$slideNewMessages") && chatCompact.contains("opticume$lastNewMsgNs"),
                        "ChatCompactMixin slides newly arriving messages");

                String recipeBook = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/RecipeBookMixin.java"));
                TestSupport.assertTrue(recipeBook.contains("opticume$animateRecipeBookOpen") && recipeBook.contains("opticume$animateRecipeBookClose"),
                        "RecipeBookMixin pairs open animation push/pop");

                String tooltip = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/TooltipRenderUtilMixin.java"));
                TestSupport.assertTrue(tooltip.contains("extractTooltipBackground") && tooltip.contains("drawRoundedOutlineFloat"),
                        "TooltipRenderUtilMixin animates and renders float SDF glass tooltip");
            } catch (IOException e) {
                throw new AssertionError("Failed to verify animation mixins: " + e.getMessage(), e);
            }
        });

        TestSupport.test("Strict audit fixes: RETURN popMatrix, dark obsidian glass lists, XP badge contrast, upward sdReport", () -> {
            // XP badge contrast in Light vs Dark mode
            int lightBadge = CustomHotbarHud.resolveXpBadgeTextColor(false, 0xFF6366F1);
            int darkBadge = CustomHotbarHud.resolveXpBadgeTextColor(true, 0xFF6366F1);
            double lLum = (((lightBadge >> 16) & 0xFF) * 0.2126 + ((lightBadge >> 8) & 0xFF) * 0.7152 + (lightBadge & 0xFF) * 0.0722) / 255.0;
            double dLum = (((darkBadge >> 16) & 0xFF) * 0.2126 + ((darkBadge >> 8) & 0xFF) * 0.7152 + (darkBadge & 0xFF) * 0.0722) / 255.0;
            TestSupport.assertTrue(lLum < 0.35, "Light-mode XP badge uses dark ink");
            TestSupport.assertTrue(dLum > 0.50, "Dark-mode XP badge uses bright ink");

            // sdReport must point UP (inside at apex y=-0.42, wider near base y=+0.38 than near top y=-0.32)
            TestSupport.assertTrue(TextureAssets.sdReport(0.0f, -0.40f) < 0.0f, "sdReport apex is filled");
            TestSupport.assertTrue(TextureAssets.sdReport(0.45f, -0.32f) > 0.0f, "sdReport upper side is narrow (outside)");
            TestSupport.assertTrue(TextureAssets.sdReport(0.45f, 0.38f) < 0.0f, "sdReport lower base is wide (inside)");
            TestSupport.assertTrue(TextureAssets.sdReport(0.0f, 0.90f) > 0.0f, "sdReport stays clear of bottom edge");
            TestSupport.assertTrue(TextureAssets.sdReport(0.0f, -0.90f) > 0.0f, "sdReport stays clear of top edge");

            try {
                TestSupport.assertTrue(Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/ScreenBackgroundMixin.java"))
                        .contains("at = @At(\"RETURN\")"), "ScreenBackgroundMixin pops on RETURN");
                TestSupport.assertTrue(Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/RecipeBookMixin.java"))
                        .contains("at = @At(\"RETURN\")"), "RecipeBookMixin pops on RETURN");
                TestSupport.assertTrue(Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/HandledScreenMixin.java"))
                        .contains("extractContents\", at = @At(\"RETURN\")"), "HandledScreenMixin pops on RETURN");

                String chatCompact = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/ChatCompactMixin.java"));
                TestSupport.assertTrue(chatCompact.contains("opticume$slideNewMessagesEnd") && chatCompact.contains("pushMatrix()"),
                        "ChatCompactMixin pairs pushMatrix/popMatrix for new message slide");

                String tooltip = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/TooltipRenderUtilMixin.java"));
                TestSupport.assertFalse(tooltip.contains("graphics.pose()"),
                        "TooltipRenderUtilMixin never mutates graphics.pose() without push/pop");

                String selList = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/AbstractSelectionListMixin.java"));
                TestSupport.assertTrue(selList.contains("0xBA10131C"), "AbstractSelectionListMixin uses dark obsidian glass");
                String social = Files.readString(Path.of("src/main/java/dev/opticumeclient/mixin/SocialInteractionsScreenMixin.java"));
                TestSupport.assertTrue(social.contains("0xCC10131C"), "SocialInteractionsScreenMixin uses dark obsidian glass");
            } catch (IOException e) {
                throw new AssertionError("Failed to verify strict audit invariants: " + e.getMessage(), e);
            }
        });
    }
}
