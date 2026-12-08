package dev.opticumeclient.client.modules.other;

import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import dev.opticumeclient.client.util.ChatUtils;
import dev.opticumeclient.client.util.ServerDetection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fingerprints the active server anticheat using Ping/Transaction ID patterns,
 * server brand strings, and known server host heuristics.
 */
public class AntiCheatDetectModule extends Module {
    private static AntiCheatDetectModule INSTANCE;

    private final BooleanSetting chatNotify = new BooleanSetting("ChatNotify", "Сообщать о найденном античите в чат", true);
    private final BooleanSetting toastNotify = new BooleanSetting("ToastNotify", "Показывать уведомление в HUD", true);
    private final BooleanSetting autoSuggestPreset = new BooleanSetting("SuggestPreset", "Подсказывать подходящий пресет ауры", true);

    private final Object stateLock = new Object();
    private volatile String detectedAntiCheat = "Unknown";
    private String lastBrand = "";
    private final List<Integer> recentPingIds = new ArrayList<>(12);
    private boolean reportedForSession = false;

    public AntiCheatDetectModule() {
        super("AntiCheatDetect", "Определение серверного античита по Ping-транзакциям и бренду", Category.OTHER);
        INSTANCE = this;
        addSetting(chatNotify);
        addSetting(toastNotify);
        addSetting(autoSuggestPreset);
    }

    public static AntiCheatDetectModule getInstance() {
        return INSTANCE;
    }

    @Override
    public String getDisplaySuffix() {
        return detectedAntiCheat;
    }

    public String getDetectedAntiCheat() {
        return detectedAntiCheat;
    }

    public void onServerReset() {
        synchronized (stateLock) {
            recentPingIds.clear();
            lastBrand = "";
            detectedAntiCheat = "Unknown";
            reportedForSession = false;
        }
    }

    public void onBrandReceived(String brand) {
        if (brand == null) return;
        String[] alert;
        synchronized (stateLock) {
            lastBrand = brand.toLowerCase(Locale.ROOT);
            alert = evaluateHeuristicLocked();
        }
        dispatchAlert(alert);
    }

    public void onPingPacket(int pingId) {
        String[] alert = null;
        synchronized (stateLock) {
            if (recentPingIds.size() >= 10) {
                recentPingIds.remove(0);
            }
            recentPingIds.add(pingId);
            if (isEnabled()) {
                alert = evaluateHeuristicLocked();
            }
        }
        dispatchAlert(alert);
    }

    private String[] evaluateHeuristicLocked() {
        String candidate = "Unknown";

        if (ServerDetection.isFunTime() || ServerDetection.isHolyWorld() || ServerDetection.isSpooky()) {
            candidate = "Grim";
        } else if (ServerDetection.addressContains("hypixel")) {
            candidate = "Watchdog";
        } else if (ServerDetection.addressContains("reallyworld")) {
            candidate = "Matrix";
        } else if (recentPingIds.size() >= 3) {
            int p0 = recentPingIds.get(0);
            int p1 = recentPingIds.get(1);
            int p2 = recentPingIds.get(2);
            if (p0 < 0 && p1 == p0 - 1 && p2 == p1 - 1) {
                candidate = "Grim";
            } else if (Math.abs(p1 - p0) > 10000 || (p0 < -32768 && p1 < -32768)) {
                candidate = "Polar";
            } else if (p0 > 0 && p1 == p0 + 1 && p2 == p1 + 1) {
                candidate = "Matrix/Vulcan";
            } else if (p0 < 0 && p1 < 0 && Math.abs(p1 - p0) <= 5) {
                candidate = "Intave/Grim";
            }
        }

        if ("Unknown".equals(candidate) && !lastBrand.isEmpty()) {
            if (lastBrand.contains("grim")) candidate = "Grim";
            else if (lastBrand.contains("polar")) candidate = "Polar";
            else if (lastBrand.contains("matrix")) candidate = "Matrix";
            else if (lastBrand.contains("intave")) candidate = "Intave";
        }

        if (!"Unknown".equals(candidate) && !candidate.equals(detectedAntiCheat)) {
            detectedAntiCheat = candidate;
            if (!reportedForSession && isEnabled()) {
                reportedForSession = true;
                String hint = autoSuggestPreset.isEnabled() ? " (пресет: " + suggestPresetName(candidate) + ")" : "";
                return new String[]{candidate, hint};
            }
        }
        return null;
    }

    private void dispatchAlert(String[] alert) {
        if (alert == null || !isEnabled()) return;
        String ac = alert[0];
        String hint = alert[1];
        Runnable task = () -> {
            if (toastNotify.isEnabled()) {
                HudAlertBus.getInstance().addCustomAlert("AntiCheatDetect", ac + hint, true);
            }
            if (chatNotify.isEnabled()) {
                ChatUtils.sendClientMessage("Обнаружен античит: §b" + ac + "§7" + hint);
            }
        };
        if (mc != null && !mc.isSameThread()) {
            mc.execute(task);
        } else {
            task.run();
        }
    }

    private static String suggestPresetName(String ac) {
        return switch (ac) {
            case "Grim" -> "FunTime / Grim";
            case "Polar" -> "Polar";
            case "Watchdog" -> "Hypixel";
            case "Matrix", "Matrix/Vulcan" -> "Matrix";
            default -> "Default";
        };
    }
}
