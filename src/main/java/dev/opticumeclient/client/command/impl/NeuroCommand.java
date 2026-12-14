package dev.opticumeclient.client.command.impl;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.opticumeclient.client.combat.neuro.GruRotationModel;
import dev.opticumeclient.client.combat.neuro.NeuroDatasetRecorder;
import dev.opticumeclient.client.combat.neuro.NeuroQuickEvaluator;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaConfig;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaGuard;
import dev.opticumeclient.client.combat.neuro.arena.NeuroArenaLauncher;
import dev.opticumeclient.client.command.ClientCommand;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code .neuro <record|stop|train|stats|reset|list|select|delete|trim|merge|test|arena>}
 * controls GRU neuro-rotation datasets, validation, training, and Singleplayer sparring arena.
 */
public final class NeuroCommand extends ClientCommand {
    public NeuroCommand() {
        super("neuro", "Датасет, проверка, склейка и арена GRU (.neuro list|select|delete|merge|test|trim|arena)");
    }

    @Override
    public void build(LiteralArgumentBuilder<SharedSuggestionProvider> builder) {
        builder.then(literal("record").executes(ctx -> {
            NeuroDatasetRecorder.getInstance().startRecording();
            ChatUtils.sendClientMessage("Запись датасета движений мыши §aвключена§7.");
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("stop").executes(ctx -> {
            NeuroDatasetRecorder.getInstance().stopRecording();
            ChatUtils.sendClientMessage("Запись остановлена. Сэмплов в датасете: §e" + NeuroDatasetRecorder.getInstance().getSampleCount());
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("stats").executes(ctx -> {
            NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
            ChatUtils.sendClientMessage("GRU Neuro: файл=§b" + rec.getActiveDatasetName()
                    + "§7, статус=" + (rec.isRecording() ? "§aREC" : "§7IDLE")
                    + "§7, сэмплов=§e" + rec.getSampleCount());
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("list").executes(ctx -> {
            NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
            String active = rec.getActiveDatasetName();
            List<NeuroDatasetRecorder.DatasetInfo> infos = rec.listDatasetInfos();
            if (infos.isEmpty()) {
                ChatUtils.sendClientMessage("Сохранённых датасетов .csv нет.");
                return SINGLE_SUCCESS;
            }
            ChatUtils.sendClientMessage("Датасеты (" + infos.size() + "):");
            for (NeuroDatasetRecorder.DatasetInfo info : infos) {
                String mark = info.name().equalsIgnoreCase(active) ? "§a* " : "§7  ";
                long kb = Math.max(1L, (info.fileSizeBytes() + 1023L) / 1024L);
                ChatUtils.sendClientMessage(mark + "§b" + info.name() + " §7(" + info.sampleCount()
                        + " samp, " + info.sessionCount() + " sess, " + kb + " KB)");
            }
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("select").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String raw = StringArgumentType.getString(ctx, "name").trim();
            NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
            if (rec.selectDataset(raw)) {
                ChatUtils.sendClientMessage("Выбран датасет §b" + rec.getActiveDatasetName()
                        + " §7(сэмплов: §e" + rec.getSampleCount() + "§7).");
            } else {
                ChatUtils.sendError("Не удалось выбрать датасет \"" + raw + "\".");
            }
            return SINGLE_SUCCESS;
        })));
        builder.then(literal("delete").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
            String raw = StringArgumentType.getString(ctx, "name").trim();
            String clean = NeuroDatasetRecorder.sanitizeDatasetName(raw);
            if (clean == null) {
                ChatUtils.sendError("Недопустимое имя датасета \"" + raw + "\".");
                return SINGLE_SUCCESS;
            }
            NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
            boolean wasRecordingActive = rec.isRecording() && clean.equalsIgnoreCase(rec.getActiveDatasetName());
            if (rec.deleteDataset(clean)) {
                ChatUtils.sendClientMessage("Датасет §e" + clean + " §fудалён"
                        + (wasRecordingActive ? " §7(запись остановлена)" : "") + ".");
            } else {
                ChatUtils.sendError("Датасет \"" + clean + "\" не найден.");
            }
            return SINGLE_SUCCESS;
        })));
        builder.then(literal("trim").then(argument("count", IntegerArgumentType.integer(1, 64_000)).executes(ctx -> {
            int count = IntegerArgumentType.getInteger(ctx, "count");
            int removed = NeuroDatasetRecorder.getInstance().trimLastSamples(count);
            ChatUtils.sendClientMessage("Обрезано последних сэмплов: §e" + removed
                    + " §7(осталось: " + NeuroDatasetRecorder.getInstance().getSampleCount() + ").");
            return SINGLE_SUCCESS;
        })));
        builder.then(literal("merge").then(argument("args", StringArgumentType.greedyString()).executes(ctx -> {
            String raw = StringArgumentType.getString(ctx, "args").trim();
            String[] tokens = raw.split("\\s+");
            if (tokens.length < 3) {
                ChatUtils.sendError("Использование: .neuro merge <outName> <src1> <src2> [src3...]");
                return SINGLE_SUCCESS;
            }
            String outName = tokens[0];
            List<String> sources = new ArrayList<>();
            for (int i = 1; i < tokens.length; i++) {
                sources.add(tokens[i]);
            }
            NeuroDatasetRecorder.MergeResult res = NeuroDatasetRecorder.getInstance().mergeDatasets(sources, outName, false);
            if (res.success()) {
                ChatUtils.sendClientMessage("Склейка завершена: §b" + res.targetName()
                        + " §7(" + res.totalSamples() + " сэмплов, " + res.sessionCount() + " сессий"
                        + (res.skippedLines() > 0 ? ", пропущено битых: " + res.skippedLines() : "")
                        + (res.truncated() ? ", обрезано до 64000" : "") + ").");
            } else {
                ChatUtils.sendError("Ошибка склейки: " + res.message());
            }
            return SINGLE_SUCCESS;
        })));
        builder.then(literal("test")
                .executes(ctx -> runQuickTest(null))
                .then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "name").trim();
                    return runQuickTest(name);
                })));
        builder.then(literal("train").executes(ctx -> {
            var samples = NeuroDatasetRecorder.getInstance().getSamples();
            int used = GruRotationModel.getInstance().trainFromDataset(samples, 6, 0.015f);
            if (used <= 0) {
                ChatUtils.sendError("Нужно минимум 8 сэмплов (запиши бой через .neuro record).");
            } else if (GruRotationModel.getInstance().hasSaveFailed()) {
                ChatUtils.sendError("GRU модель обучена на §e" + used + " §cсэмплах (в памяти), но не удалось сохранить веса на диск!");
            } else {
                ChatUtils.sendClientMessage("GRU модель обучена на §e" + used + " §7сэмплах и сохранена в opticumeclient/neuro/.");
            }
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("reset").executes(ctx -> {
            NeuroDatasetRecorder.getInstance().clear();
            GruRotationModel.getInstance().resetToDefaultWeights();
            ChatUtils.sendClientMessage("Активный датасет очищен, веса GRU сброшены к базовым.");
            return SINGLE_SUCCESS;
        }));

        LiteralArgumentBuilder<SharedSuggestionProvider> arena = literal("arena");
        arena.then(literal("start").executes(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (!NeuroArenaGuard.canLaunchFromClient(mc)) {
                ChatUtils.sendError("Neuro Arena доступна только в одиночном мире!");
                return SINGLE_SUCCESS;
            }
            if (NeuroArenaLauncher.launchArena(mc, mc != null ? mc.gui.screen() : null)) {
                ChatUtils.sendClientMessage("Запуск §bNeuro Arena (SP)§7...");
            }
            return SINGLE_SUCCESS;
        }));
        arena.then(literal("stop").executes(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (!NeuroArenaGuard.isInDedicatedArena(mc)) {
                ChatUtils.sendError("Вы не находитесь в одиночной Neuro Arena.");
                return SINGLE_SUCCESS;
            }
            NeuroArenaConfig.requestStopBot();
            ChatUtils.sendClientMessage("Бот Neuro Arena остановлен.");
            return SINGLE_SUCCESS;
        }));
        arena.then(literal("reset").executes(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (!NeuroArenaGuard.isInDedicatedArena(mc)) {
                ChatUtils.sendError("Сброс доступен только внутри одиночной Neuro Arena.");
                return SINGLE_SUCCESS;
            }
            NeuroArenaConfig.requestResetArena();
            ChatUtils.sendClientMessage("Арена и бот перезапускаются...");
            return SINGLE_SUCCESS;
        }));
        arena.then(literal("mode").then(argument("mode", StringArgumentType.greedyString()).executes(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (!NeuroArenaGuard.canLaunchFromClient(mc)) {
                ChatUtils.sendError("Neuro Arena доступна только в одиночном мире!");
                return SINGLE_SUCCESS;
            }
            String rawMode = StringArgumentType.getString(ctx, "mode");
            NeuroArenaConfig.BotMode mode = NeuroArenaConfig.BotMode.fromString(rawMode);
            NeuroArenaConfig.setBotMode(mode);
            ChatUtils.sendClientMessage("Режим бота Neuro Arena: §b" + mode.label());
            return SINGLE_SUCCESS;
        })));
        builder.then(arena);
    }

    private static int runQuickTest(String datasetName) {
        NeuroDatasetRecorder rec = NeuroDatasetRecorder.getInstance();
        String resolved = (datasetName == null || datasetName.isBlank())
                ? rec.getActiveDatasetName()
                : NeuroDatasetRecorder.sanitizeDatasetName(datasetName);
        if (resolved == null) {
            ChatUtils.sendError("Недопустимое имя датасета.");
            return SINGLE_SUCCESS;
        }
        NeuroDatasetRecorder.DatasetReadReport dr = rec.readDatasetReport(resolved);
        GruRotationModel.WeightSnapshot snap = GruRotationModel.getInstance().captureSnapshot();
        GruRotationModel.WeightSnapshot defSnap = GruRotationModel.createDefaultSnapshot();
        NeuroQuickEvaluator.QuickCheckReport report = NeuroQuickEvaluator.evaluateAndStore(resolved, dr, snap, defSnap, false);

        String col = switch (report.verdict()) {
            case PASS -> "§a";
            case WARN -> "§e";
            case FAIL -> "§c";
        };
        ChatUtils.sendClientMessage(String.format(Locale.US,
                "Quick Check [%s§7]: %s%s §7| MAE Y/P=§f%.2f°/%.2f° §7| RMSE Y/P=§f%.2f°/%.2f° §7| Dir=§b%.0f%% §7| ΔBase=§e%+.1f%% §7| §7avg=%.1fµs p99=%.1fµs",
                report.datasetName(), col, report.verdict().name(),
                report.maeYawDeg(), report.maePitchDeg(),
                report.rmseYawDeg(), report.rmsePitchDeg(),
                report.directionAgreementPct(), report.deltaRmsePct(),
                report.avgInferenceMicros(), report.p99InferenceMicros()));
        for (String hint : report.hints()) {
            ChatUtils.sendClientMessage("  §7• " + hint);
        }
        return SINGLE_SUCCESS;
    }
}
