package dev.opticumeclient.client.command.impl;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.opticumeclient.client.command.ClientCommand;
import dev.opticumeclient.client.config.ConfigDirtyTracker;
import dev.opticumeclient.client.config.ConfigManager;
import dev.opticumeclient.client.config.ConfigPolicyStore;
import dev.opticumeclient.client.config.ConfigRecoveryManager;
import dev.opticumeclient.client.config.ServerAutoConfigManager;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code .config load <name> [mod1,mod2] | save/delete/auto <name> | export | import [name] | autoconfig ... | list}
 */
public final class ConfigCommand extends ClientCommand {
    public ConfigCommand() {
        super("config", "Управление конфигами (.config load <name> [mod1,mod2]/save/delete/auto/export/import/autoconfig | list)", "cfg");
    }

    @Override
    public void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder) {
        builder.then(literal("list").executes(ctx -> {
            ConfigManager cm = ConfigManager.getInstance();
            List<String> configs = cm.listConfigs();
            String active = cm.getActiveConfigName();
            ChatUtils.sendClientMessage("Конфиги (" + configs.size() + ", активный: §a" + active + "§f): §b"
                    + String.join("§7, §b", configs));
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("load").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String raw = StringArgumentType.getString(ctx, "name").trim();
            ConfigManager cm = ConfigManager.getInstance();
            if (cm.configExists(raw)) {
                if (cm.loadConfig(raw)) {
                    ChatUtils.sendClientMessage("Конфиг §a" + cm.getActiveConfigName() + " §fзагружен.");
                } else {
                    ChatUtils.sendError("Не удалось загрузить конфиг \"" + raw + "\".");
                }
                return SINGLE_SUCCESS;
            }

            // Partial module import: ".config load <configName> <mod1,mod2,...>"
            String matchedCfg = null;
            String remainder = null;
            for (int pos = raw.lastIndexOf(' '); pos > 0; pos = raw.lastIndexOf(' ', pos - 1)) {
                String candidate = raw.substring(0, pos).trim();
                if (cm.configExists(candidate)) {
                    matchedCfg = candidate;
                    remainder = raw.substring(pos + 1).trim();
                    break;
                }
            }
            if (matchedCfg != null && remainder != null && !remainder.isBlank()) {
                List<String> requested = new ArrayList<>();
                for (String token : remainder.split("[,\\s]+")) {
                    if (!token.isBlank()) {
                        requested.add(token.trim());
                    }
                }
                ConfigManager.PartialLoadResult res = cm.loadConfigModules(matchedCfg, requested);
                if (!res.configFound()) {
                    ChatUtils.sendError("Не удалось прочитать конфиг \"" + matchedCfg + "\".");
                } else {
                    if (!res.loadedModules().isEmpty()) {
                        ChatUtils.sendClientMessage("Из конфига §b" + res.configName() + " §fзагружены модули: §a"
                                + String.join("§7, §a", res.loadedModules()));
                    }
                    if (!res.missingModules().isEmpty()) {
                        ChatUtils.sendError("Не найдены в конфиге или клиенте: " + String.join(", ", res.missingModules()));
                    }
                }
            } else {
                ChatUtils.sendError("Конфиг \"" + raw + "\" не найден.");
            }
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("save").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String name = StringArgumentType.getString(ctx, "name").trim();
            ConfigManager cm = ConfigManager.getInstance();
            if (cm.saveConfig(name)) {
                ChatUtils.sendClientMessage("Конфиг сохранён как §a" + cm.getActiveConfigName() + "§f.");
            } else {
                ChatUtils.sendError("Не удалось сохранить конфиг \"" + name + "\".");
            }
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("delete").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String name = StringArgumentType.getString(ctx, "name").trim();
            ConfigManager cm = ConfigManager.getInstance();
            String sanitized = cm.sanitizeConfigName(name);
            if (!sanitized.equalsIgnoreCase(name)) {
                ChatUtils.sendError("Недопустимое имя конфига \"" + name + "\".");
            } else if (cm.isBuiltInPreset(sanitized)) {
                ChatUtils.sendError("Встроенный пресет \"" + sanitized + "\" нельзя удалить.");
            } else if (cm.deleteConfig(sanitized)) {
                ChatUtils.sendClientMessage("Конфиг §e" + sanitized + " §fудалён.");
            } else {
                ChatUtils.sendError("Конфиг \"" + sanitized + "\" не найден.");
            }
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("auto").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String name = StringArgumentType.getString(ctx, "name").trim();
            ConfigManager cm = ConfigManager.getInstance();
            cm.setAutoLoadConfig(name);
            ChatUtils.sendClientMessage("Автозагрузка установлена на §b" + cm.getAutoLoadConfigName() + "§f.");
            return SINGLE_SUCCESS;
        })));

        builder.then(literal("export").executes(ctx -> {
            ConfigManager cm = ConfigManager.getInstance();
            String code = cm.exportActiveConfigCode();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(code);
            }
            ChatUtils.sendClientMessage("Код конфига §a" + cm.getActiveConfigName()
                    + " §fскопирован в буфер обмена (§7" + code.length() + " симв.§f).");
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("import")
                .executes(ctx -> importFromClipboard(null))
                .then(argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> importFromClipboard(StringArgumentType.getString(ctx, "name").trim()))));

        builder.then(literal("autoconfig")
                .then(literal("on").executes(ctx -> {
                    ServerAutoConfigManager.getInstance().setEnabled(true);
                    ChatUtils.sendClientMessage("Server Auto-Config: §aON");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("off").executes(ctx -> {
                    ServerAutoConfigManager.getInstance().setEnabled(false);
                    ChatUtils.sendClientMessage("Server Auto-Config: §cOFF");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("restore")
                        .then(literal("on").executes(ctx -> {
                            ServerAutoConfigManager.getInstance().setRestoreOnDisconnect(true);
                            ChatUtils.sendClientMessage("Auto-Config Restore on Disconnect: §aON");
                            return SINGLE_SUCCESS;
                        }))
                        .then(literal("off").executes(ctx -> {
                            ServerAutoConfigManager.getInstance().setRestoreOnDisconnect(false);
                            ChatUtils.sendClientMessage("Auto-Config Restore on Disconnect: §cOFF");
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("list").executes(ctx -> {
                    ServerAutoConfigManager sac = ServerAutoConfigManager.getInstance();
                    List<ServerAutoConfigManager.ServerMapping> rules = sac.getMappings();
                    ChatUtils.sendClientMessage("Auto-Config [" + (sac.isEnabled() ? "§aON" : "§cOFF")
                            + "§f, restore: " + (sac.isRestoreOnDisconnect() ? "§aON" : "§cOFF")
                            + "§f], правил: " + rules.size());
                    for (ServerAutoConfigManager.ServerMapping m : rules) {
                        ChatUtils.sendClientMessage(" §7- §e" + m.pattern() + " §7-> §b" + m.configName()
                                + (m.builtin() ? " §8(built-in)" : ""));
                    }
                    return SINGLE_SUCCESS;
                }))
                .then(literal("set")
                        .then(argument("pattern", StringArgumentType.word())
                                .then(argument("configName", StringArgumentType.greedyString()).executes(ctx -> {
                                    String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                                    String cfgName = StringArgumentType.getString(ctx, "configName").trim();
                                    if (ServerAutoConfigManager.getInstance().setRule(pattern, cfgName)) {
                                        ChatUtils.sendClientMessage("Правило §e" + pattern + " §7-> §b" + cfgName + " §fсохранено.");
                                    } else {
                                        ChatUtils.sendError("Некорректный шаблон или имя конфига.");
                                    }
                                    return SINGLE_SUCCESS;
                                }))))
                .then(literal("del")
                        .then(argument("pattern", StringArgumentType.greedyString()).executes(ctx -> {
                            String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                            if (ServerAutoConfigManager.getInstance().removeRule(pattern)) {
                                ChatUtils.sendClientMessage("Правило §e" + pattern + " §fудалено.");
                            } else {
                                ChatUtils.sendError("Правило \"" + pattern + "\" не найдено.");
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("reset").executes(ctx -> {
                    ServerAutoConfigManager.getInstance().resetDefaultRules();
                    ChatUtils.sendClientMessage("Встроенные правила Auto-Config обновлены (пользовательские сохранены).");
                    return SINGLE_SUCCESS;
                })));

        builder.then(literal("autosave")
                .then(literal("status").executes(ctx -> {
                    ConfigManager cm = ConfigManager.getInstance();
                    ConfigPolicyStore ps = ConfigPolicyStore.getInstance();
                    String active = cm.getActiveConfigName();
                    boolean dirty = ConfigDirtyTracker.getInstance().isDirty();
                    ChatUtils.sendClientMessage("Auto-Save: global=" + (ps.isGlobalAutoSaveEnabled() ? "§aON" : "§cOFF")
                            + "§f (" + ps.getAutoSaveIntervalSec() + "s), active=§b" + active
                            + (dirty ? " §e*" : "") + "§f [AS=" + (ps.isAutoSaveEnabled(active) ? "§aON" : "§cOFF")
                            + "§f, Protected=" + (ps.isProtected(active) ? "§eYES" : "§7NO") + "§f]");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("on").executes(ctx -> {
                    ConfigPolicyStore.getInstance().setGlobalAutoSaveEnabled(true);
                    ChatUtils.sendClientMessage("Global Auto-Save: §aON");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("off").executes(ctx -> {
                    ConfigPolicyStore.getInstance().setGlobalAutoSaveEnabled(false);
                    ChatUtils.sendClientMessage("Global Auto-Save: §cOFF");
                    return SINGLE_SUCCESS;
                }))
                .then(argument("name", StringArgumentType.word())
                        .then(literal("on").executes(ctx -> setConfigAutoSave(StringArgumentType.getString(ctx, "name"), true)))
                        .then(literal("off").executes(ctx -> setConfigAutoSave(StringArgumentType.getString(ctx, "name"), false)))));

        builder.then(literal("protect")
                .then(literal("on").executes(ctx -> setConfigProtect(ConfigManager.getInstance().getActiveConfigName(), true)))
                .then(literal("off").executes(ctx -> setConfigProtect(ConfigManager.getInstance().getActiveConfigName(), false)))
                .then(argument("name", StringArgumentType.word())
                        .then(literal("on").executes(ctx -> setConfigProtect(StringArgumentType.getString(ctx, "name"), true)))
                        .then(literal("off").executes(ctx -> setConfigProtect(StringArgumentType.getString(ctx, "name"), false)))));

        builder.then(literal("recovery")
                .then(literal("status").executes(ctx -> {
                    ConfigPolicyStore ps = ConfigPolicyStore.getInstance();
                    ConfigRecoveryManager rm = ConfigRecoveryManager.getInstance();
                    ChatUtils.sendClientMessage("Recovery: " + (ps.isRecoveryEnabled() ? "§aON" : "§cOFF")
                            + "§f (" + ps.getRecoveryIntervalSec() + "s), pending="
                            + (rm.hasPendingRecovery() ? ("§eYES §7(" + rm.getPendingSourceConfig() + " @ " + rm.formatPendingTimestamp() + ")") : "§7NO"));
                    return SINGLE_SUCCESS;
                }))
                .then(literal("restore").executes(ctx -> {
                    if (ConfigRecoveryManager.getInstance().restoreRecovery()) {
                        ChatUtils.sendClientMessage("§a[Recovery] §fСнимок восстановлен в память для §b"
                                + ConfigManager.getInstance().getActiveConfigName() + " §e(*)§f.");
                    } else {
                        ChatUtils.sendError("Активный снимок Recovery не найден.");
                    }
                    return SINGLE_SUCCESS;
                }))
                .then(literal("saveas").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                    String target = StringArgumentType.getString(ctx, "name").trim();
                    String saved = ConfigRecoveryManager.getInstance().saveRecoveryAs(target);
                    if (saved != null) {
                        ChatUtils.sendClientMessage("§a[Recovery] §fСнимок сохранён как §b" + saved + "§f.");
                    } else {
                        ChatUtils.sendError("Не удалось сохранить Recovery.");
                    }
                    return SINGLE_SUCCESS;
                })))
                .then(literal("clear").executes(ctx -> {
                    ConfigRecoveryManager.getInstance().dismissPendingRecovery();
                    ChatUtils.sendClientMessage("Снимок Recovery очищен.");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("dismiss").executes(ctx -> {
                    ConfigRecoveryManager.getInstance().dismissPendingRecovery();
                    ChatUtils.sendClientMessage("Снимок Recovery отклонён.");
                    return SINGLE_SUCCESS;
                })));

        builder.then(literal("minimize")
                .then(literal("off").executes(ctx -> setMinimizeMode(ConfigPolicyStore.MinimizePromptMode.OFF)))
                .then(literal("restore").executes(ctx -> setMinimizeMode(ConfigPolicyStore.MinimizePromptMode.ON_RESTORE)))
                .then(literal("native").executes(ctx -> setMinimizeMode(ConfigPolicyStore.MinimizePromptMode.NATIVE_WIN32)))
                .then(literal("focus")
                        .then(literal("on").executes(ctx -> {
                            ConfigPolicyStore.getInstance().setPromptOnFocusLoss(true);
                            ChatUtils.sendClientMessage("Prompt on Focus Loss: §aON");
                            return SINGLE_SUCCESS;
                        }))
                        .then(literal("off").executes(ctx -> {
                            ConfigPolicyStore.getInstance().setPromptOnFocusLoss(false);
                            ChatUtils.sendClientMessage("Prompt on Focus Loss: §cOFF");
                            return SINGLE_SUCCESS;
                        }))));
    }

    private static int setConfigAutoSave(String rawName, boolean enabled) {
        String clean = ConfigManager.getInstance().sanitizeConfigName(rawName);
        if (!ConfigPolicyStore.getInstance().setAutoSave(clean, enabled)) {
            ChatUtils.sendError("Нельзя включить Auto-Save для защищённого/встроенного конфига \"" + clean + "\".");
        } else {
            ChatUtils.sendClientMessage("Auto-Save для §b" + clean + "§f: " + (enabled ? "§aON" : "§cOFF"));
        }
        return SINGLE_SUCCESS;
    }

    private static int setConfigProtect(String rawName, boolean enabled) {
        String clean = ConfigManager.getInstance().sanitizeConfigName(rawName);
        if (!ConfigPolicyStore.getInstance().setProtected(clean, enabled)) {
            ChatUtils.sendError("Встроенный пресет \"" + clean + "\" всегда защищён.");
        } else {
            ChatUtils.sendClientMessage("Защита (Protected) для §b" + clean + "§f: " + (enabled ? "§eON" : "§7OFF"));
        }
        return SINGLE_SUCCESS;
    }

    private static int setMinimizeMode(ConfigPolicyStore.MinimizePromptMode mode) {
        ConfigPolicyStore.getInstance().setMinimizePromptMode(mode);
        ChatUtils.sendClientMessage("Minimize Prompt: §b" + mode.getDisplayName());
        return SINGLE_SUCCESS;
    }

    private static int importFromClipboard(String preferredName) {
        Minecraft mc = Minecraft.getInstance();
        String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
        try {
            String imported = ConfigManager.getInstance().importConfigCode(clip, preferredName);
            ChatUtils.sendClientMessage("Конфиг импортирован как §a" + imported + "§f.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            ChatUtils.sendError("Ошибка импорта конфига: " + e.getMessage());
        }
        return SINGLE_SUCCESS;
    }
}
