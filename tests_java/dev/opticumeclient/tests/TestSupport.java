package dev.opticumeclient.tests;

import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.command.CommandDataStore;
import dev.opticumeclient.client.config.ConfigAutoSaveService;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.config.WindowLifecycleController;
import dev.opticumeclient.client.gui.SystemTheme;
import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.render.ThemeManager;
import dev.opticumeclient.client.script.ScriptManager;
import dev.opticumeclient.client.services.auth.BanTrackerStore;
import dev.opticumeclient.client.services.network.ProxyManager;
import dev.opticumeclient.client.ui.menu.MenuConfigStore;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

public final class TestSupport {
    @FunctionalInterface
    public interface ThrowingPathConsumer {
        void accept(Path gameDir) throws Exception;
    }

    private static int suitePassed = 0;
    private static int suiteFailed = 0;
    private static int totalPassed = 0;
    private static int totalFailed = 0;
    private static boolean bootstrapped = false;

    private TestSupport() {
    }

    public static void markBootstrapped() {
        bootstrapped = true;
    }

    public static void resetTotals() {
        suitePassed = 0;
        suiteFailed = 0;
        totalPassed = 0;
        totalFailed = 0;
    }

    public static int getTotalPassed() {
        return totalPassed;
    }

    public static int getTotalFailed() {
        return totalFailed;
    }

    public static void runSuite(String suiteName, Runnable suiteBody) {
        suitePassed = 0;
        suiteFailed = 0;
        System.out.println("[SUITE] " + suiteName);
        try {
            suiteBody.run();
        } catch (Throwable t) {
            suiteFailed++;
            totalFailed++;
            System.out.println("  FAIL: <suite-setup> -> " + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace(System.out);
        }
        System.out.printf("  => %s: %d passed, %d failed%n", suiteName, suitePassed, suiteFailed);
    }

    public static void test(String name, Runnable body) {
        try {
            body.run();
            suitePassed++;
            totalPassed++;
            System.out.println("  PASS: " + name);
        } catch (AssertionError ae) {
            suiteFailed++;
            totalFailed++;
            System.out.println("  FAIL: " + name + " -> " + ae.getMessage());
        } catch (Throwable t) {
            suiteFailed++;
            totalFailed++;
            System.out.println("  FAIL: " + name + " -> unexpected " + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace(System.out);
        }
    }

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertFalse(boolean condition, String message) {
        if (condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void assertEquals(int expected, int actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void assertEquals(long expected, long actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    public static void assertNear(double expected, double actual, double eps, String message) {
        if (Double.isNaN(actual) || Double.isInfinite(actual) || Math.abs(expected - actual) > eps) {
            throw new AssertionError(message + " (expected=" + expected + " +/- " + eps + ", actual=" + actual + ")");
        }
    }

    public static void assertNotNull(Object actual, String message) {
        if (actual == null) {
            throw new AssertionError(message + " (actual was null)");
        }
    }

    public static void assertNull(Object actual, String message) {
        if (actual != null) {
            throw new AssertionError(message + " (expected null, actual=" + actual + ")");
        }
    }

    public static void assertThrows(Class<? extends Throwable> expectedType, Runnable body, String message) {
        try {
            body.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return;
            }
            throw new AssertionError(message + " (expected " + expectedType.getSimpleName()
                    + ", threw " + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
        }
        throw new AssertionError(message + " (expected " + expectedType.getSimpleName() + ", nothing thrown)");
    }

    public static void fail(String message) {
        throw new AssertionError(message);
    }

    public static void resetAllSingletons() {
        try {
            PanicModule pm = PanicModule.getInstance();
            if (pm != null && pm.isEnabled()) {
                pm.setEnabled(false);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (bootstrapped) {
                HudAlertBus.setSuppressAlerts(false);
                HudAlertBus.getInstance().clear();
            }
        } catch (Throwable ignored) {
        }
        try {
            ConfigManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ConfigDirtyTracker.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ConfigPolicyStore.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ConfigRecoveryManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            WindowLifecycleController.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ConfigAutoSaveService.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ServerAutoConfigManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ScriptManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ThemeManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            MenuConfigStore.resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            SystemTheme.resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            BanTrackerStore.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            ProxyManager.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            GruRotationModel.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            NeuroDatasetRecorder.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            dev.opticumeclient.client.combat.neuro.NeuroQuickEvaluator.resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            dev.opticumeclient.client.combat.neuro.arena.NeuroArenaConfig.resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            CommandDataStore.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            AutoBuyConfig.resetForTests();
        } catch (Throwable ignored) {
        }
        try {
            dev.opticumeclient.client.modules.optimization.OptionsBackupStore.getInstance().resetForTests();
        } catch (Throwable ignored) {
        }
    }

    public static void withTempGameDir(ThrowingPathConsumer body) {
        String prevProp = System.getProperty("opticume.gameDir");
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("opticume_unit_");
            System.setProperty("opticume.gameDir", tmp.toAbsolutePath().toString());
            resetAllSingletons();
            body.accept(tmp);
        } catch (AssertionError ae) {
            throw ae;
        } catch (RuntimeException re) {
            throw re;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            resetAllSingletons();
            if (prevProp != null) {
                System.setProperty("opticume.gameDir", prevProp);
            } else {
                System.clearProperty("opticume.gameDir");
            }
            if (tmp != null) {
                deleteRecursively(tmp);
            }
        }
    }

    private static void deleteRecursively(Path root) {
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
    }
}
