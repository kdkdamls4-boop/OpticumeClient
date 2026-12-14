package dev.opticumeclient.client.command.impl;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.opticumeclient.client.autobuy.AutoBuyConfig;
import dev.opticumeclient.client.autobuy.AutoBuyConfigManager;
import dev.opticumeclient.client.autobuy.AutoBuyEngine;
import dev.opticumeclient.client.autobuy.AutoBuyPresets;
import dev.opticumeclient.client.autobuy.AutoBuyReport;
import dev.opticumeclient.client.autobuy.ItemEntry;
import dev.opticumeclient.client.command.ClientCommand;
import dev.opticumeclient.client.gui.ClickGuiScreen;
import dev.opticumeclient.client.modules.other.AutoBuyModule;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Locale;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.string;

/**
 * {@code .autobuy} / {@code .ab} command for toggling, stats, blacklist management, and AutoPay.
 */
public final class AutoBuyCommand extends ClientCommand {
    private static final Minecraft mc = Minecraft.getInstance();

    public AutoBuyCommand() {
        super("autobuy", "Управление AutoBuy (.ab | toggle | add | remove | config | preset | stats | blacklist | pay)", "ab");
    }

    @Override
    public void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder) {
        builder.executes(context -> {
            openGui();
            return SINGLE_SUCCESS;
        });

        builder.then(literal("items").executes(context -> {
            openGui();
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("gui").executes(context -> {
            openGui();
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("toggle").executes(context -> {
            AutoBuyConfig cfg = AutoBuyConfig.cfg();
            cfg.enabled = !cfg.enabled;
            AutoBuyModule mod = AutoBuyModule.getInstance();
            if (mod != null) mod.setEnabled(cfg.enabled);
            AutoBuyConfig.save();
            ChatUtils.sendClientMessage("AutoBuy: " + (cfg.enabled ? "§aВКЛ" : "§cВЫКЛ"));
            return SINGLE_SUCCESS;
        }));

        for (String compactCmd : new String[]{"compact", "antispam"}) {
            builder.then(literal(compactCmd).executes(context -> {
                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                cfg.compactChat = !cfg.compactChat;
                AutoBuyModule mod = AutoBuyModule.getInstance();
                if (mod != null) mod.compactChat.setValue(cfg.compactChat);
                AutoBuyConfig.save();
                ChatUtils.sendClientMessage("§6[AutoBuy] Анти-спам чата: " + (cfg.compactChat ? "§aВКЛ" : "§cВЫКЛ"));
                return SINGLE_SUCCESS;
            }));
        }

        builder.then(literal("stats").executes(context -> {
            AutoBuyConfig cfg = AutoBuyConfig.cfg();
            long profit = cfg.totalEarned - cfg.totalSpent;
            ChatUtils.sendClientMessage("§e[AutoBuy Отчёт]");
            ChatUtils.sendClientMessage("§7Потрачено: §c" + AutoBuyReport.formatMoney(cfg.totalSpent) + " §7(куплено: " + cfg.totalBoughtCount + ")");
            ChatUtils.sendClientMessage("§7Заработано: §a" + AutoBuyReport.formatMoney(cfg.totalEarned) + " §7(продано: " + cfg.totalSoldCount + ")");
            ChatUtils.sendClientMessage("§7Профит: " + (profit >= 0 ? "§a+" : "§c") + AutoBuyReport.formatMoney(profit));
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("resetstats").executes(context -> {
            AutoBuyConfig.cfg().resetStats();
            ChatUtils.sendClientMessage("§a[AutoBuy] Статистика сброшена!");
            return SINGLE_SUCCESS;
        }));

        for (String alias : new String[]{"nick", "blacklist", "ignore", "ban"}) {
            builder.then(createNickSubcommand(alias));
        }

        builder.then(createPaySubcommand("pay"));
        builder.then(createPaySubcommand("autopay"));

        builder.then(createAddSubcommand());
        builder.then(createRemoveSubcommand());
        builder.then(createConfigSubcommand());
        builder.then(createPresetSubcommand());
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createAddSubcommand() {
        return literal("add")
                .then(literal("hand")
                        .executes(ctx -> addFromHand(0L))
                        .then(argument("maxPrice", string()).executes(ctx -> {
                            Long parsed = AutoBuyReport.parseItemPriceInput(getString(ctx, "maxPrice"));
                            if (parsed == null) {
                                ChatUtils.sendError("[AutoBuy] Неверная цена. Пример: 500k, 2.5m, 150000");
                                return SINGLE_SUCCESS;
                            }
                            return addFromHand(parsed);
                        })))
                .then(argument("spec", greedyString())
                        .suggests((ctx, b) -> {
                            String rem = b.getRemaining().toLowerCase(Locale.ROOT);
                            if (!rem.contains(" ")) {
                                if ("hand".startsWith(rem)) b.suggest("hand");
                                int count = 0;
                                for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
                                    String full = id.toString();
                                    String path = id.getPath();
                                    if (full.startsWith(rem) || path.startsWith(rem)) {
                                        b.suggest(full);
                                        if (++count >= 40) break;
                                    }
                                }
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> addFromSpec(getString(ctx, "spec"))));
    }

    private static int addFromHand(long maxPrice) {
        if (mc == null || mc.player == null) {
            ChatUtils.sendError("[AutoBuy] Игрок недоступен.");
            return SINGLE_SUCCESS;
        }
        ItemStack stack = mc.player.getMainHandItem();
        if (stack.isEmpty()) {
            ChatUtils.sendError("[AutoBuy] Возьмите предмет в основную руку!");
            return SINGLE_SUCCESS;
        }
        ItemEntry entry = ItemEntry.fromItemStack(stack, maxPrice);
        if (entry == null) {
            ChatUtils.sendError("[AutoBuy] Не удалось распознать предмет в руке.");
            return SINGLE_SUCCESS;
        }
        AutoBuyConfig.cfg().addOrUpdateUserEntry(entry);
        String priceStr = maxPrice > 0L ? " до " + AutoBuyReport.formatMoney(maxPrice) : " (цена 0 — задайте в GUI)";
        ChatUtils.sendClientMessage("§a[AutoBuy] Добавлен предмет из руки: §f" + entry.displayName + "§7" + priceStr);
        return SINGLE_SUCCESS;
    }

    private static int addFromSpec(String rawSpec) {
        if (rawSpec == null || rawSpec.isBlank()) {
            ChatUtils.sendError("[AutoBuy] Использование: .ab add <itemId|hand> <maxPrice> [name=...]");
            return SINGLE_SUCCESS;
        }
        String spec = rawSpec.trim();
        int nameIdx = spec.toLowerCase(Locale.ROOT).indexOf("name=");
        String customName = null;
        if (nameIdx >= 0) {
            customName = spec.substring(nameIdx + 5).replace("\"", "").trim();
            spec = spec.substring(0, nameIdx).trim();
        }
        String[] parts = spec.split("\\s+");
        if (parts.length == 0) {
            ChatUtils.sendError("[AutoBuy] Укажите itemId и цену.");
            return SINGLE_SUCCESS;
        }
        String rawId = parts[0].trim();
        if ("hand".equalsIgnoreCase(rawId)) {
            long price = 0L;
            if (parts.length >= 2) {
                Long parsed = AutoBuyReport.parseItemPriceInput(parts[1]);
                if (parsed == null) {
                    ChatUtils.sendError("[AutoBuy] Неверная цена: " + parts[1]);
                    return SINGLE_SUCCESS;
                }
                price = parsed;
            }
            return addFromHand(price);
        }

        String normalizedId = rawId.contains(":") ? rawId.toLowerCase(Locale.ROOT) : "minecraft:" + rawId.toLowerCase(Locale.ROOT);
        Identifier parsedId = Identifier.tryParse(normalizedId);
        if (parsedId == null || !BuiltInRegistries.ITEM.containsKey(parsedId)) {
            ChatUtils.sendError("[AutoBuy] Неизвестный ID предмета: " + rawId);
            return SINGLE_SUCCESS;
        }
        Item item = BuiltInRegistries.ITEM.getValue(parsedId);
        if (item == Items.AIR) {
            ChatUtils.sendError("[AutoBuy] Нельзя добавить minecraft:air.");
            return SINGLE_SUCCESS;
        }
        long maxPrice = 0L;
        if (parts.length >= 2) {
            Long parsedPrice = AutoBuyReport.parseItemPriceInput(parts[1]);
            if (parsedPrice == null) {
                ChatUtils.sendError("[AutoBuy] Неверная цена: " + parts[1]);
                return SINGLE_SUCCESS;
            }
            maxPrice = parsedPrice;
        }

        ItemEntry entry = new ItemEntry();
        entry.itemId = parsedId.toString();
        String vanillaName = new ItemStack(item).getHoverName().getString();
        entry.displayName = (customName != null && !customName.isBlank()) ? customName : vanillaName;
        entry.matchDisplayName = (customName != null && !customName.isBlank());
        entry.searchQuery = entry.displayName;
        entry.maxUnitPrice = maxPrice;
        entry.userAdded = true;
        entry.enabled = true;
        entry.server = "CUSTOM";
        entry.isArmor = entry.isArmor();
        entry.ensureEntryId();
        AutoBuyConfig.cfg().addOrUpdateUserEntry(entry);

        ChatUtils.sendClientMessage("§a[AutoBuy] Добавлен предмет: §f" + entry.displayName
                + " §7(" + entry.itemId + "), макс. цена: §6"
                + (maxPrice > 0L ? AutoBuyReport.formatMoney(maxPrice) : "любая"));
        return SINGLE_SUCCESS;
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createRemoveSubcommand() {
        return literal("remove")
                .then(argument("target", greedyString())
                        .suggests((ctx, b) -> {
                            String rem = b.getRemaining().toLowerCase(Locale.ROOT);
                            for (ItemEntry e : AutoBuyConfig.cfg().entries) {
                                if (e != null && e.userAdded) {
                                    if (e.displayName != null && e.displayName.toLowerCase(Locale.ROOT).startsWith(rem)) {
                                        b.suggest(e.displayName);
                                    } else if (e.itemId != null && e.itemId.toLowerCase(Locale.ROOT).startsWith(rem)) {
                                        b.suggest(e.itemId);
                                    }
                                }
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> {
                            String target = cleanPlayer(getString(ctx, "target"));
                            if (AutoBuyConfig.cfg().removeUserEntry(target)) {
                                ChatUtils.sendClientMessage("§a[AutoBuy] Пользовательский предмет удалён: §f" + target);
                            } else {
                                ChatUtils.sendError("[AutoBuy] Пользовательский предмет не найден: " + target);
                            }
                            return SINGLE_SUCCESS;
                        }));
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createConfigSubcommand() {
        return literal("config")
                .then(literal("list").executes(ctx -> {
                    AutoBuyConfigManager mgr = AutoBuyConfigManager.getInstance();
                    List<String> names = mgr.listProfileNames();
                    ChatUtils.sendClientMessage("§6[AutoBuy] Профили (§f" + names.size()
                            + "§6, активный: §a" + mgr.getActiveProfileName()
                            + "§6, старт: §b" + mgr.getAutoLoadProfileName() + "§6): §f"
                            + String.join(", ", names));
                    return SINGLE_SUCCESS;
                }))
                .then(literal("load").then(argument("name", greedyString())
                        .suggests((ctx, b) -> suggestProfiles(b))
                        .executes(ctx -> {
                            String name = getString(ctx, "name").trim();
                            if (AutoBuyConfigManager.getInstance().loadProfile(name)) {
                                ChatUtils.sendClientMessage("§a[AutoBuy] Загружен профиль: §f"
                                        + AutoBuyConfigManager.getInstance().getActiveProfileName());
                            } else {
                                ChatUtils.sendError("[AutoBuy] Профиль не найден или недопустимое имя: " + name);
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("save").then(argument("name", greedyString())
                        .suggests((ctx, b) -> suggestProfiles(b))
                        .executes(ctx -> {
                            String name = getString(ctx, "name").trim();
                            if (AutoBuyConfigManager.getInstance().saveProfile(name)) {
                                ChatUtils.sendClientMessage("§a[AutoBuy] Профиль сохранён: §f"
                                        + AutoBuyConfigManager.getInstance().getActiveProfileName());
                            } else {
                                ChatUtils.sendError("[AutoBuy] Недопустимое имя профиля: " + name);
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("create").then(argument("name", greedyString()).executes(ctx -> {
                    String name = getString(ctx, "name").trim();
                    if (AutoBuyConfigManager.getInstance().createProfile(name, true)) {
                        ChatUtils.sendClientMessage("§a[AutoBuy] Создан профиль: §f"
                                + AutoBuyConfigManager.getInstance().getActiveProfileName());
                    } else {
                        ChatUtils.sendError("[AutoBuy] Профиль уже существует или имя недопустимо: " + name);
                    }
                    return SINGLE_SUCCESS;
                })))
                .then(literal("rename").then(argument("oldName", string())
                        .suggests((ctx, b) -> suggestProfiles(b))
                        .then(argument("newName", greedyString()).executes(ctx -> {
                            String oldN = cleanPlayer(getString(ctx, "oldName"));
                            String newN = getString(ctx, "newName").trim();
                            if (AutoBuyConfigManager.getInstance().renameProfile(oldN, newN)) {
                                ChatUtils.sendClientMessage("§a[AutoBuy] Профиль переименован в: §f"
                                        + AutoBuyConfigManager.sanitizeProfileName(newN));
                            } else {
                                ChatUtils.sendError("[AutoBuy] Не удалось переименовать (Default защищён или имя занято).");
                            }
                            return SINGLE_SUCCESS;
                        }))))
                .then(literal("delete").then(argument("name", greedyString())
                        .suggests((ctx, b) -> suggestProfiles(b))
                        .executes(ctx -> {
                            String name = getString(ctx, "name").trim();
                            if (AutoBuyConfigManager.getInstance().deleteProfile(name)) {
                                ChatUtils.sendClientMessage("§e[AutoBuy] Профиль удалён: §f" + name);
                            } else {
                                ChatUtils.sendError("[AutoBuy] Нельзя удалить профиль (Default защищён или не найден).");
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("autoload").then(argument("name", greedyString())
                        .suggests((ctx, b) -> suggestProfiles(b))
                        .executes(ctx -> {
                            String name = getString(ctx, "name").trim();
                            if (AutoBuyConfigManager.getInstance().setAutoLoadProfile(name)) {
                                ChatUtils.sendClientMessage("§a[AutoBuy] Автозагрузка при старте: §b"
                                        + AutoBuyConfigManager.getInstance().getAutoLoadProfileName());
                            } else {
                                ChatUtils.sendError("[AutoBuy] Профиль не найден: " + name);
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("undo").executes(ctx -> {
                    if (AutoBuyConfigManager.getInstance().restoreUndoSnapshot()) {
                        ChatUtils.sendClientMessage("§a[AutoBuy] Состояние восстановлено из последнего снапшота.");
                    } else {
                        ChatUtils.sendError("[AutoBuy] Нет доступного снапшота для отката.");
                    }
                    return SINGLE_SUCCESS;
                }))
                .then(literal("default").executes(ctx -> {
                    if (AutoBuyConfigManager.getInstance().restoreUserDefault()) {
                        ChatUtils.sendClientMessage("§a[AutoBuy] Восстановлен ваш эталонный профиль Default.");
                    } else {
                        ChatUtils.sendError("[AutoBuy] Эталонный Default не найден.");
                    }
                    return SINGLE_SUCCESS;
                }))
                .then(literal("savedefault").executes(ctx -> {
                    AutoBuyConfigManager.getInstance().saveUserDefault();
                    ChatUtils.sendClientMessage("§a[AutoBuy] Текущие настройки сохранены как «Мой Default».");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("export").executes(ctx -> {
                    String code = AutoBuyConfigManager.getInstance().exportActiveProfileCode();
                    if (mc != null && mc.keyboardHandler != null) {
                        mc.keyboardHandler.setClipboard(code);
                    }
                    ChatUtils.sendClientMessage("§a[AutoBuy] Код профиля скопирован в буфер (OC_AB1:, " + code.length() + " симв.).");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("import")
                        .executes(ctx -> {
                            String clip = (mc != null && mc.keyboardHandler != null) ? mc.keyboardHandler.getClipboard() : "";
                            return executeImportCode(clip);
                        })
                        .then(argument("code", greedyString()).executes(ctx -> executeImportCode(getString(ctx, "code")))));
    }

    private static int executeImportCode(String code) {
        try {
            String name = AutoBuyConfigManager.getInstance().importProfileCode(code, null);
            ChatUtils.sendClientMessage("§a[AutoBuy] Импортирован профиль: §f" + name);
        } catch (Exception e) {
            ChatUtils.sendError("[AutoBuy] Ошибка импорта: " + e.getMessage());
        }
        return SINGLE_SUCCESS;
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createPresetSubcommand() {
        return literal("preset")
                .then(argument("presetName", string())
                        .suggests((ctx, b) -> {
                            for (String k : new String[]{"hw_meta", "hw_consumables", "ft_farm", "clear"}) {
                                if (k.startsWith(b.getRemaining().toLowerCase(Locale.ROOT))) b.suggest(k);
                            }
                            return b.buildFuture();
                        })
                        .executes(ctx -> runPresetCommand(getString(ctx, "presetName"), "noparse"))
                        .then(argument("mode", string())
                                .suggests((ctx, b) -> {
                                    for (String m : new String[]{"parse", "noparse"}) {
                                        if (m.startsWith(b.getRemaining().toLowerCase(Locale.ROOT))) b.suggest(m);
                                    }
                                    return b.buildFuture();
                                })
                                .executes(ctx -> runPresetCommand(getString(ctx, "presetName"), getString(ctx, "mode")))));
    }

    private static int runPresetCommand(String rawPreset, String rawMode) {
        AutoBuyPresets.Preset preset = switch (rawPreset.toLowerCase(Locale.ROOT)) {
            case "hw_meta", "hwmeta", "meta" -> AutoBuyPresets.Preset.HW_META;
            case "hw_consumables", "hwconsumables", "consumables", "rashod" -> AutoBuyPresets.Preset.HW_CONSUMABLES;
            case "ft_farm", "ftfarm", "farm" -> AutoBuyPresets.Preset.FT_FARM;
            case "clear", "reset" -> AutoBuyPresets.Preset.CLEAR;
            default -> null;
        };
        if (preset == null) {
            ChatUtils.sendError("[AutoBuy] Неизвестный пресет. Доступно: hw_meta, hw_consumables, ft_farm, clear");
            return SINGLE_SUCCESS;
        }
        AutoBuyPresets.ApplyMode mode = "parse".equalsIgnoreCase(rawMode)
                ? AutoBuyPresets.ApplyMode.WITH_MARKET_ANALYSIS
                : AutoBuyPresets.ApplyMode.WITHOUT_ANALYSIS;
        List<ItemEntry> matched = AutoBuyPresets.apply(preset, mode);
        if (preset == AutoBuyPresets.Preset.CLEAR) {
            ChatUtils.sendClientMessage("§e[AutoBuy] Все предметы отключены и обнулены (доступен откат .ab config undo).");
        } else {
            ChatUtils.sendClientMessage("§a[AutoBuy] Пресет §f" + preset.label + "§a применён ("
                    + matched.size() + " предм., режим: " + (mode == AutoBuyPresets.ApplyMode.WITH_MARKET_ANALYSIS ? "анализ рынка" : "без анализа") + ").");
        }
        return SINGLE_SUCCESS;
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestProfiles(
            com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        String rem = b.getRemaining().toLowerCase(Locale.ROOT);
        for (String name : AutoBuyConfigManager.getInstance().listProfileNames()) {
            if (name != null && name.toLowerCase(Locale.ROOT).startsWith(rem)) {
                b.suggest(name);
            }
        }
        return b.buildFuture();
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createNickSubcommand(String name) {
        return literal(name)
                .then(literal("add").then(argument("player", string())
                        .suggests((ctx, b) -> suggestOnlinePlayers(b))
                        .executes(ctx -> {
                            String player = cleanPlayer(getString(ctx, "player"));
                            if (player.isEmpty()) return SINGLE_SUCCESS;
                            AutoBuyConfig cfg = AutoBuyConfig.cfg();
                            if (cfg.ignored(player)) {
                                ChatUtils.sendClientMessage("§6[AutoBuy] §cИгрок §f" + player + " §cуже в ЧС!");
                            } else {
                                cfg.addBan(player);
                                ChatUtils.sendClientMessage("§6[AutoBuy] §aИгрок §f" + player + " §aдобавлен в ЧС!");
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("remove").then(argument("player", string())
                        .suggests((ctx, b) -> suggestBanned(b))
                        .executes(ctx -> removeBanned(getString(ctx, "player")))))
                .then(literal("del").then(argument("player", string())
                        .suggests((ctx, b) -> suggestBanned(b))
                        .executes(ctx -> removeBanned(getString(ctx, "player")))))
                .then(literal("list").executes(ctx -> {
                    AutoBuyConfig cfg = AutoBuyConfig.cfg();
                    if (cfg.banList.isEmpty()) {
                        ChatUtils.sendClientMessage("§6[AutoBuy] §eЧёрный список пуст.");
                    } else {
                        ChatUtils.sendClientMessage("§6[AutoBuy] ЧС (§f" + cfg.banList.size() + "§6): §f" + String.join(", ", cfg.banList));
                    }
                    return SINGLE_SUCCESS;
                }))
                .then(literal("clear").executes(ctx -> {
                    AutoBuyConfig.cfg().clearBans();
                    ChatUtils.sendClientMessage("§6[AutoBuy] §aЧёрный список очищен!");
                    return SINGLE_SUCCESS;
                }))
                .then(argument("directPlayer", string())
                        .suggests((ctx, b) -> suggestOnlinePlayers(b))
                        .executes(ctx -> {
                            String player = cleanPlayer(getString(ctx, "directPlayer"));
                            if (!player.isEmpty()) {
                                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                                if (!cfg.ignored(player)) {
                                    cfg.addBan(player);
                                    ChatUtils.sendClientMessage("§6[AutoBuy] §aИгрок §f" + player + " §aдобавлен в ЧС!");
                                }
                            }
                            return SINGLE_SUCCESS;
                        }));
    }

    private static int removeBanned(String raw) {
        String player = cleanPlayer(raw);
        AutoBuyConfig cfg = AutoBuyConfig.cfg();
        if (cfg.ignored(player)) {
            cfg.removeBan(player);
            ChatUtils.sendClientMessage("§6[AutoBuy] §aИгрок §f" + player + " §aудалён из ЧС!");
        } else {
            ChatUtils.sendClientMessage("§6[AutoBuy] §cИгрок §f" + player + " §cне найден в ЧС!");
        }
        return SINGLE_SUCCESS;
    }

    private LiteralArgumentBuilder<SharedSuggestionProvider> createPaySubcommand(String name) {
        return literal(name)
                .executes(ctx -> {
                    AutoBuyConfig cfg = AutoBuyConfig.cfg();
                    ChatUtils.sendClientMessage("§6[AutoPay] " + (cfg.autoPay ? "§aВКЛ" : "§cВЫКЛ")
                            + " §7| Получатель: §f" + (cfg.autoPayNick.isEmpty() ? "—" : cfg.autoPayNick)
                            + " §7| Сумма: §f" + (cfg.autoPayAmount / 1_000_000L) + "кк"
                            + " §7| Остаток: §f" + (cfg.autoPayKeepBalance / 1_000_000L) + "кк");
                    return SINGLE_SUCCESS;
                })
                .then(literal("toggle").executes(ctx -> {
                    AutoBuyConfig cfg = AutoBuyConfig.cfg();
                    cfg.autoPay = !cfg.autoPay;
                    AutoBuyModule mod = AutoBuyModule.getInstance();
                    if (mod != null) mod.autoPay.setValue(cfg.autoPay);
                    AutoBuyConfig.save();
                    ChatUtils.sendClientMessage("§6[AutoPay] Авто-перевод: " + (cfg.autoPay ? "§aВКЛ" : "§cВЫКЛ"));
                    return SINGLE_SUCCESS;
                }))
                .then(literal("nick").then(argument("recipient", string())
                        .suggests((ctx, b) -> suggestOnlinePlayers(b))
                        .executes(ctx -> {
                            String recipient = cleanPlayer(getString(ctx, "recipient"));
                            if (!recipient.isEmpty()) {
                                AutoBuyConfig cfg = AutoBuyConfig.cfg();
                                cfg.autoPayNick = recipient;
                                AutoBuyModule mod = AutoBuyModule.getInstance();
                                if (mod != null) mod.autoPayNick.setText(recipient);
                                AutoBuyConfig.save();
                                ChatUtils.sendClientMessage("§6[AutoPay] Получатель: §f" + recipient);
                            }
                            return SINGLE_SUCCESS;
                        })))
                .then(literal("amount").then(argument("value", string()).executes(ctx -> {
                    Long amount = parseMoneyInput(getString(ctx, "value"));
                    if (amount == null || amount < 1_000_000L || amount > 100_000_000L) {
                        ChatUtils.sendError("[AutoPay] Укажите сумму от 1кк до 100кк!");
                        return SINGLE_SUCCESS;
                    }
                    AutoBuyConfig cfg = AutoBuyConfig.cfg();
                    cfg.autoPayAmount = amount;
                    AutoBuyModule mod = AutoBuyModule.getInstance();
                    if (mod != null) mod.autoPayAmount.setValue(amount / 1_000_000.0);
                    AutoBuyConfig.save();
                    ChatUtils.sendClientMessage("§6[AutoPay] Сумма перевода: §f" + (amount / 1_000_000L) + "кк");
                    return SINGLE_SUCCESS;
                })))
                .then(literal("keep").then(argument("value", string()).executes(ctx -> {
                    Long keep = parseMoneyInput(getString(ctx, "value"));
                    if (keep == null || keep < 0L || keep > 100_000_000L) {
                        ChatUtils.sendError("[AutoPay] Укажите остаток от 0кк до 100кк!");
                        return SINGLE_SUCCESS;
                    }
                    AutoBuyConfig cfg = AutoBuyConfig.cfg();
                    cfg.autoPayKeepBalance = keep;
                    AutoBuyModule mod = AutoBuyModule.getInstance();
                    if (mod != null) mod.autoPayKeep.setValue(keep / 1_000_000.0);
                    AutoBuyConfig.save();
                    ChatUtils.sendClientMessage("§6[AutoPay] Остаток баланса: §f" + (keep / 1_000_000L) + "кк");
                    return SINGLE_SUCCESS;
                })))
                .then(literal("send").executes(ctx -> {
                    AutoBuyEngine.INSTANCE.autoPay.forcePay();
                    ChatUtils.sendClientMessage("§6[AutoPay] Запрошен перевод баланса...");
                    return SINGLE_SUCCESS;
                }))
                .then(literal("now").executes(ctx -> {
                    AutoBuyEngine.INSTANCE.autoPay.forcePay();
                    ChatUtils.sendClientMessage("§6[AutoPay] Запрошен перевод баланса...");
                    return SINGLE_SUCCESS;
                }));
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestOnlinePlayers(
            com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        if (mc.getConnection() != null) {
            String rem = b.getRemaining().toLowerCase(Locale.ROOT);
            for (PlayerInfo entry : mc.getConnection().getOnlinePlayers()) {
                if (entry != null && entry.getProfile() != null && entry.getProfile().name() != null) {
                    String pName = entry.getProfile().name();
                    if (pName.toLowerCase(Locale.ROOT).startsWith(rem)) b.suggest(pName);
                }
            }
        }
        return b.buildFuture();
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestBanned(
            com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        String rem = b.getRemaining().toLowerCase(Locale.ROOT);
        for (String s : AutoBuyConfig.cfg().banList) {
            if (s != null && s.toLowerCase(Locale.ROOT).startsWith(rem)) b.suggest(s);
        }
        return b.buildFuture();
    }

    private static String cleanPlayer(String raw) {
        return raw == null ? "" : raw.replace("\"", "").replace("'", "").trim();
    }

    public static Long parseMoneyInput(String str) {
        if (str == null || str.isBlank()) return null;
        String clean = str.replace("\"", "").replace("'", "").trim().toLowerCase(Locale.ROOT);
        long multiplier = 1L;
        if (clean.endsWith("kk") || clean.endsWith("кк") || clean.endsWith("m") || clean.endsWith("м") || clean.endsWith("млн")) {
            multiplier = 1_000_000L;
            clean = clean.replaceAll("[a-zа-я]", "");
        } else if (clean.endsWith("k") || clean.endsWith("к") || clean.endsWith("тыс")) {
            multiplier = 1_000L;
            clean = clean.replaceAll("[a-zа-я]", "");
        }
        clean = clean.replace(',', '.').replaceAll("[\\s\\u00A0]", "");
        try {
            double val = Double.parseDouble(clean);
            if (multiplier == 1L && val <= 100.0) {
                val *= 1_000_000.0;
            } else {
                val *= multiplier;
            }
            return (long) Math.round(val);
        } catch (Exception e) {
            return null;
        }
    }

    private static void openGui() {
        mc.execute(ClickGuiScreen::openOnAutoBuy);
    }
}
