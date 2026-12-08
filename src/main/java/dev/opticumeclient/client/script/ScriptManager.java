package dev.opticumeclient.client.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.opticumeclient.client.command.CommandManager;
import dev.opticumeclient.client.hud.HudAlertBus;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.modules.ModuleManager;
import dev.opticumeclient.client.modules.combat.LegitAuraModule;
import dev.opticumeclient.client.modules.combat.OpticumeAuraModule;
import dev.opticumeclient.client.modules.other.PanicModule;
import dev.opticumeclient.client.util.AtomicFileWriter;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Runtime automation script engine (.oc 2.0) loading {@code *.oc} rules from
 * {@code <gameDir>/opticumeclient/scripts/} with event triggers ({@code on_totem_pop},
 * {@code on_hurt}, {@code on_kill}, {@code on_chat}), placeholders, cooldowns, persistent
 * enabled state ({@code scripts_state.json}), and parse/runtime diagnostics.
 */
public final class ScriptManager {
    public enum TriggerType {
        TICK,
        ON_TOTEM_POP,
        ON_HURT,
        ON_KILL,
        ON_CHAT
    }

    public enum ChatMatchMode {
        ANY,
        CONTAINS,
        REGEX
    }

    public record RuleAction(String verb, String arg) {
    }

    public record ScriptRule(
            TriggerType trigger,
            int intervalTicks,
            int cooldownTicks,
            ChatMatchMode chatMatchMode,
            String chatPattern,
            Pattern compiledChatPattern,
            String condition,
            List<RuleAction> actions,
            int sourceLine
    ) {
        public ScriptRule(String condition, int intervalTicks, List<RuleAction> actions) {
            this(TriggerType.TICK, intervalTicks, 0, ChatMatchMode.ANY, "", null, condition, actions, 0);
        }
    }

    public record ParseResult(List<ScriptRule> rules, List<String> errors) {
    }

    public record EventContext(
            String target,
            String message,
            String damageSource,
            boolean selfPop,
            float health
    ) {
        public static final EventContext EMPTY = new EventContext("", "", "", false, -1.0f);
    }

    public static final class LoadedScript {
        public final String name;
        public boolean enabled;
        public final List<ScriptRule> rules;
        public final File sourceFile;
        public final List<String> parseErrors;
        public long lastTickRan = 0L;
        public long lastTriggeredAtMs = 0L;
        public long triggerCount = 0L;
        public String lastRuntimeError = "";

        LoadedScript(String name, boolean enabled, List<ScriptRule> rules, File sourceFile, List<String> parseErrors) {
            this.name = name;
            this.enabled = enabled;
            this.rules = rules;
            this.sourceFile = sourceFile;
            this.parseErrors = parseErrors != null ? parseErrors : Collections.emptyList();
        }
    }

    private static final ScriptManager INSTANCE = new ScriptManager();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String STATE_FILE_NAME = "scripts_state.json";
    private static final int MAX_SCRIPT_DEPTH = 8;
    private static final long ATTACK_TTL_MS = 5000L;
    private static final Pattern STRIP_HEX_COLOR = Pattern.compile("(?i)§x(§[0-9a-f]){6}");
    private static final Pattern STRIP_LEGACY_COLOR = Pattern.compile("(?i)§[0-9a-fk-orx]");

    private final Map<String, LoadedScript> scripts = new LinkedHashMap<>();
    private final Set<String> disabledScripts = new LinkedHashSet<>();
    private final Map<ScriptRule, Long> lastRuleFireTick = new IdentityHashMap<>();
    private final Map<Integer, Long> recentAttackedEntityIds = new HashMap<>();
    private final ThreadLocal<Integer> execDepth = ThreadLocal.withInitial(() -> 0);

    private File scriptsDir;
    private String cachedGameDirPath;
    private boolean initialized = false;
    private long tickCounter = 0L;
    private long lastHurtEventTick = Long.MIN_VALUE;
    private int prevHurtTime = 0;
    private int lastKilledEntityId = Integer.MIN_VALUE;
    private long lastKilledAtMs = 0L;

    private ScriptManager() {
    }

    public static ScriptManager getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (initialized && resolvedPath.equals(cachedGameDirPath)) {
            return;
        }
        cachedGameDirPath = resolvedPath;
        initialized = true;
        scriptsDir = new File(gameDir, "opticumeclient/scripts");
        boolean freshlyCreated = !scriptsDir.exists();
        if (freshlyCreated) {
            scriptsDir.mkdirs();
            writeExampleScript();
        }
        loadPersistentState();
        reload();
    }

    private void ensureLoadedDirOnly() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (scriptsDir != null && resolvedPath.equals(cachedGameDirPath)) {
            if (!scriptsDir.exists()) scriptsDir.mkdirs();
            return;
        }
        cachedGameDirPath = resolvedPath;
        scriptsDir = new File(gameDir, "opticumeclient/scripts");
        if (!scriptsDir.exists()) {
            scriptsDir.mkdirs();
        }
    }

    public synchronized void resetForTests() {
        initialized = false;
        scriptsDir = null;
        cachedGameDirPath = null;
        scripts.clear();
        disabledScripts.clear();
        lastRuleFireTick.clear();
        recentAttackedEntityIds.clear();
        tickCounter = 0L;
        lastHurtEventTick = Long.MIN_VALUE;
        prevHurtTime = 0;
        lastKilledEntityId = Integer.MIN_VALUE;
        lastKilledAtMs = 0L;
        execDepth.remove();
    }

    public synchronized void setTickCounterForTests(long tick) {
        this.tickCounter = Math.max(0L, tick);
    }

    public synchronized void advanceTicksForTests(long delta) {
        this.tickCounter = Math.max(0L, this.tickCounter + delta);
    }

    public void dispatchEventForTests(TriggerType trigger, EventContext ctx) {
        fireEventOnMainThread(trigger, ctx);
    }

    public synchronized File getScriptsDir() {
        ensureLoaded();
        return scriptsDir;
    }

    public void openScriptsFolder() {
        File dir = getScriptsDir();
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", dir.getAbsolutePath()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", dir.getAbsolutePath()).start();
            } else {
                new ProcessBuilder("xdg-open", dir.getAbsolutePath()).start();
            }
        } catch (Throwable ignored) {
        }
    }

    private void writeExampleScript() {
        File example = new File(scriptsDir, "auto_sprint_example.oc.disabled");
        if (example.exists()) return;
        String sample = """
                # OpticumeClient Runtime Script 2.0 Example (rename to .oc and click Reload)
                # Triggers:
                #   every <ticks> [if <cond>] -> <actions>
                #   on_totem_pop [cooldown <t>] [if self|enemy|<cond>] -> <actions>
                #   on_hurt [cooldown <t>] [if <cond>] -> <actions>
                #   on_kill [cooldown <t>] [if target <substr>|<cond>] -> <actions>
                #   on_chat [contains "<txt>" | regex "<pat>"] [cooldown <t>] [if <cond>] -> <actions>
                # Actions: toggle|enable|disable <Module> | cmd <command> | chat <msg> | notify <text> | toast <title|body>
                # Placeholders: {player} {hp} {target} {message} {damage_source} {self_pop}
                every 40 if hp < 10 -> toast Low HP!|HP: {hp}
                on_totem_pop if enemy -> toast Totem Pop|{target} popped a totem!
                on_kill -> notify Killed {target}
                """;
        try {
            Files.writeString(example.toPath(), sample, StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }

    private void loadPersistentState() {
        disabledScripts.clear();
        if (scriptsDir == null) return;
        File stateFile = new File(scriptsDir, STATE_FILE_NAME);
        if (!stateFile.isFile()) return;
        try (Reader reader = Files.newBufferedReader(stateFile.toPath(), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(reader);
            if (el != null && el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                if (obj.has("disabled") && obj.get("disabled").isJsonArray()) {
                    for (JsonElement item : obj.getAsJsonArray("disabled")) {
                        if (item.isJsonPrimitive()) {
                            String k = item.getAsString().trim().toLowerCase(Locale.ROOT);
                            if (!k.isEmpty()) {
                                disabledScripts.add(k);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void savePersistentState() {
        if (scriptsDir == null) return;
        File stateFile = new File(scriptsDir, STATE_FILE_NAME);
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        for (String key : disabledScripts) {
            arr.add(key);
        }
        root.add("disabled", arr);
        try {
            AtomicFileWriter.writeUtf8(stateFile, w -> GSON.toJson(root, w));
        } catch (Throwable ignored) {
        }
    }

    public synchronized int reload() {
        ensureLoadedDirOnly();
        loadPersistentState();
        File[] files = scriptsDir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".oc"));
        if (files == null) {
            System.err.println("[OpticumeClient] Failed to list scripts directory: " + scriptsDir);
            return -1;
        }
        Map<String, LoadedScript> previous = new LinkedHashMap<>(scripts);
        Map<String, LoadedScript> next = new LinkedHashMap<>();
        for (File f : files) {
            String fileName = f.getName();
            String name = fileName.substring(0, fileName.length() - 3);
            String key = name.toLowerCase(Locale.ROOT);
            try {
                String content = Files.readString(f.toPath(), StandardCharsets.UTF_8);
                ParseResult parsed = parseRulesWithErrors(content);
                boolean en = !disabledScripts.contains(key);
                LoadedScript ls = new LoadedScript(name, en, parsed.rules(), f, parsed.errors());
                LoadedScript prev = previous.get(key);
                if (prev != null) {
                    ls.lastTriggeredAtMs = prev.lastTriggeredAtMs;
                    ls.triggerCount = prev.triggerCount;
                }
                next.put(key, ls);
            } catch (Throwable t) {
                boolean en = !disabledScripts.contains(key);
                next.put(key, new LoadedScript(name, en, Collections.emptyList(), f,
                        List.of("Failed to read script: " + t.getMessage())));
            }
        }
        scripts.clear();
        scripts.putAll(next);
        lastRuleFireTick.clear();
        return scripts.size();
    }

    public synchronized List<LoadedScript> getScripts() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(scripts.values()));
    }

    public synchronized boolean setScriptEnabled(String name, boolean enabled) {
        if (name == null || name.isBlank()) return false;
        ensureLoaded();
        String key = name.trim().toLowerCase(Locale.ROOT);
        LoadedScript s = scripts.get(key);
        if (s == null) return false;
        s.enabled = enabled;
        if (enabled) {
            disabledScripts.remove(key);
        } else {
            disabledScripts.add(key);
        }
        savePersistentState();
        return true;
    }

    public synchronized String createTemplateScript(String rawName) {
        ensureLoaded();
        String cleaned = rawName == null ? "" : rawName.trim();
        if (cleaned.toLowerCase(Locale.ROOT).endsWith(".oc")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3).trim();
        }
        cleaned = cleaned.replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        if (cleaned.isEmpty()) {
            cleaned = "script_" + (scripts.size() + 1);
        }

        String candidate = cleaned;
        int idx = 2;
        while (new File(scriptsDir, candidate + ".oc").exists()) {
            candidate = cleaned + "_" + idx++;
        }

        File outFile = new File(scriptsDir, candidate + ".oc");
        String template = """
                # OpticumeClient Script 2.0: %s
                # Events: every <ticks>, on_totem_pop, on_hurt, on_kill, on_chat [contains|regex "..."]
                # Modifiers: cooldown <ticks> | if <always|self|enemy|hp < N|hp > N|hurt > N|on <Mod>|off <Mod>|target <str>>
                # Actions: toast <Title|Text> | notify <Text> | toggle|enable|disable <Module> | cmd <Cmd> | chat <Msg>
                # Placeholders: {player}, {hp}, {target}, {message}, {damage_source}, {self_pop}

                on_totem_pop if enemy -> toast Totem Pop|{target} popped a totem!
                on_hurt cooldown 20 if hp < 10 -> toast Low HP|HP: {hp} ({damage_source})
                """.formatted(candidate);
        try {
            AtomicFileWriter.writeUtf8(outFile, w -> w.write(template));
            reload();
            return candidate;
        } catch (Throwable t) {
            System.err.println("[OpticumeClient] Failed to create script '" + candidate + "': " + t.getMessage());
            return null;
        }
    }

    public synchronized boolean deleteScript(String name) {
        if (name == null || name.isBlank()) return false;
        ensureLoaded();
        String key = name.trim().toLowerCase(Locale.ROOT);
        LoadedScript s = scripts.get(key);
        if (s == null) return false;
        boolean deleted = true;
        if (s.sourceFile != null && s.sourceFile.exists()) {
            deleted = s.sourceFile.delete();
        }
        if (deleted) {
            scripts.remove(key);
            if (disabledScripts.remove(key)) {
                savePersistentState();
            }
        }
        return deleted;
    }

    public boolean runOnce(String name) {
        if (name == null || name.isBlank() || PanicModule.isPanicActive()) return false;
        ensureLoaded();
        LoadedScript s;
        synchronized (this) {
            s = scripts.get(name.trim().toLowerCase(Locale.ROOT));
        }
        if (s == null) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> runOnce(name));
            return true;
        }

        int depth = execDepth.get();
        if (depth >= MAX_SCRIPT_DEPTH) {
            ChatUtils.sendClientMessage("§c[Script] Recursion limit reached running '" + s.name + "'");
            return false;
        }
        execDepth.set(depth + 1);
        try {
            EventContext ctx = buildCurrentPlayerContext(mc);
            for (ScriptRule r : s.rules) {
                if (PanicModule.isPanicActive()) break;
                try {
                    if (evaluateCondition(mc, r.condition(), ctx)) {
                        executeActions(mc, r.actions(), ctx);
                        s.lastTriggeredAtMs = System.currentTimeMillis();
                        s.triggerCount++;
                        s.lastRuntimeError = "";
                    }
                } catch (Throwable t) {
                    s.lastRuntimeError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                    System.err.println("[OpticumeClient] Script error in '" + s.name + "': " + s.lastRuntimeError);
                }
            }
        } finally {
            execDepth.set(depth);
        }
        return true;
    }

    public void onTick() {
        if (PanicModule.isPanicActive()) return;
        ensureLoaded();
        tickCounter++;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;

        int curHurt = mc.player.hurtTime;
        if (prevHurtTime == 0 && curHurt > 0 && lastHurtEventTick != tickCounter) {
            lastHurtEventTick = tickCounter;
            float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
            fireEventOnMainThread(TriggerType.ON_HURT, new EventContext("", "", "generic", false, hp));
        }
        prevHurtTime = curHurt;

        List<LoadedScript> snapshot;
        synchronized (this) {
            if (scripts.isEmpty()) return;
            snapshot = new ArrayList<>(scripts.values());
        }
        int depth = execDepth.get();
        if (depth >= MAX_SCRIPT_DEPTH) return;
        execDepth.set(depth + 1);
        try {
            EventContext ctx = buildCurrentPlayerContext(mc);
            for (LoadedScript s : snapshot) {
                if (PanicModule.isPanicActive()) return;
                if (!s.enabled) continue;
                for (ScriptRule rule : s.rules) {
                    if (PanicModule.isPanicActive()) return;
                    if (rule.trigger() != TriggerType.TICK) continue;
                    try {
                        int iv = Math.max(1, rule.intervalTicks());
                        if (tickCounter % iv == 0 && canFireRuleCooldown(rule) && evaluateCondition(mc, rule.condition(), ctx)) {
                            markRuleFired(rule);
                            executeActions(mc, rule.actions(), ctx);
                            s.lastTickRan = tickCounter;
                            s.lastTriggeredAtMs = System.currentTimeMillis();
                            s.triggerCount++;
                            s.lastRuntimeError = "";
                        }
                    } catch (Throwable t) {
                        s.lastRuntimeError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                        System.err.println("[OpticumeClient] Script tick error in '" + s.name + "': " + s.lastRuntimeError);
                    }
                }
            }
        } finally {
            execDepth.set(depth);
        }
    }

    public void onTotemPop(Entity entity) {
        if (entity == null || PanicModule.isPanicActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> onTotemPop(entity));
            return;
        }
        boolean selfPop = mc != null && mc.player != null && entity == mc.player;
        float hp = (mc != null && mc.player != null) ? (mc.player.getHealth() + mc.player.getAbsorptionAmount()) : -1.0f;
        String targetName = entity.getName() != null ? entity.getName().getString() : "";
        fireEventOnMainThread(TriggerType.ON_TOTEM_POP, new EventContext(targetName, "", "", selfPop, hp));
    }

    public void onHurt(String damageSource, String attackerName) {
        if (PanicModule.isPanicActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> onHurt(damageSource, attackerName));
            return;
        }
        lastHurtEventTick = tickCounter + 1;
        float hp = (mc != null && mc.player != null) ? (mc.player.getHealth() + mc.player.getAbsorptionAmount()) : -1.0f;
        String src = (damageSource == null || damageSource.isBlank()) ? "generic" : damageSource;
        String attacker = attackerName == null ? "" : attackerName;
        fireEventOnMainThread(TriggerType.ON_HURT, new EventContext(attacker, "", src, false, hp));
    }

    public void recordAttack(Entity target) {
        if (target == null) return;
        long now = System.currentTimeMillis();
        synchronized (recentAttackedEntityIds) {
            recentAttackedEntityIds.entrySet().removeIf(e -> now - e.getValue() > ATTACK_TTL_MS);
            recentAttackedEntityIds.put(target.getId(), now);
        }
    }

    public void onEntityDeath(Entity entity) {
        if (entity == null || PanicModule.isPanicActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> onEntityDeath(entity));
            return;
        }
        if (mc != null && mc.player != null && entity == mc.player) return;
        if (!(entity instanceof LivingEntity)) return;

        long now = System.currentTimeMillis();
        if (entity.getId() == lastKilledEntityId && (now - lastKilledAtMs) < 500L) {
            return;
        }

        boolean validKill = false;
        synchronized (recentAttackedEntityIds) {
            Long attackedAt = recentAttackedEntityIds.get(entity.getId());
            if (attackedAt != null && (now - attackedAt) <= ATTACK_TTL_MS) {
                validKill = true;
            }
        }
        if (!validKill) {
            OpticumeAuraModule aura = ModuleManager.getInstance().getModule(OpticumeAuraModule.class);
            if (aura != null && aura.isEnabled() && aura.getTarget() == entity) {
                validKill = true;
            }
        }
        if (!validKill) {
            LegitAuraModule legitAura = ModuleManager.getInstance().getModule(LegitAuraModule.class);
            if (legitAura != null && legitAura.isEnabled() && legitAura.getTarget() == entity) {
                validKill = true;
            }
        }
        if (!validKill) return;

        lastKilledEntityId = entity.getId();
        lastKilledAtMs = now;
        synchronized (recentAttackedEntityIds) {
            recentAttackedEntityIds.remove(entity.getId());
        }

        float hp = (mc != null && mc.player != null) ? (mc.player.getHealth() + mc.player.getAbsorptionAmount()) : -1.0f;
        String targetName = entity.getName() != null ? entity.getName().getString() : "";
        fireEventOnMainThread(TriggerType.ON_KILL, new EventContext(targetName, "", "", false, hp));
    }

    public void onChatMessage(String rawText) {
        if (rawText == null || PanicModule.isPanicActive()) return;
        String clean = stripFormattingCodes(rawText).trim();
        if (clean.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            mc.execute(() -> onChatMessage(clean));
            return;
        }
        float hp = (mc != null && mc.player != null) ? (mc.player.getHealth() + mc.player.getAbsorptionAmount()) : -1.0f;
        fireEventOnMainThread(TriggerType.ON_CHAT, new EventContext("", clean, "", false, hp));
    }

    private void fireEventOnMainThread(TriggerType trigger, EventContext ctx) {
        if (PanicModule.isPanicActive()) return;
        ensureLoaded();
        Minecraft mc = Minecraft.getInstance();
        List<LoadedScript> snapshot;
        synchronized (this) {
            if (scripts.isEmpty()) return;
            snapshot = new ArrayList<>(scripts.values());
        }

        int depth = execDepth.get();
        if (depth >= MAX_SCRIPT_DEPTH) return;
        execDepth.set(depth + 1);
        try {
            for (LoadedScript s : snapshot) {
                if (PanicModule.isPanicActive()) return;
                if (!s.enabled) continue;
                for (ScriptRule rule : s.rules) {
                    if (PanicModule.isPanicActive()) return;
                    if (rule.trigger() != trigger) continue;
                    try {
                        if (canFireRuleCooldown(rule) && evaluateTrigger(rule, trigger, ctx, mc)) {
                            markRuleFired(rule);
                            executeActions(mc, rule.actions(), ctx);
                            s.lastTriggeredAtMs = System.currentTimeMillis();
                            s.triggerCount++;
                            s.lastRuntimeError = "";
                        }
                    } catch (Throwable t) {
                        s.lastRuntimeError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                        System.err.println("[OpticumeClient] Script event error in '" + s.name + "': " + s.lastRuntimeError);
                    }
                }
            }
        } finally {
            execDepth.set(depth);
        }
    }

    private synchronized boolean canFireRuleCooldown(ScriptRule rule) {
        if (rule.cooldownTicks() <= 0) return true;
        Long prev = lastRuleFireTick.get(rule);
        return prev == null || (tickCounter - prev) >= rule.cooldownTicks();
    }

    private synchronized void markRuleFired(ScriptRule rule) {
        if (rule.cooldownTicks() > 0) {
            lastRuleFireTick.put(rule, tickCounter);
        }
    }

    private static EventContext buildCurrentPlayerContext(Minecraft mc) {
        float hp = (mc != null && mc.player != null)
                ? (mc.player.getHealth() + mc.player.getAbsorptionAmount())
                : -1.0f;
        return new EventContext("", "", "", false, hp);
    }

    public static String stripFormattingCodes(String input) {
        if (input == null || input.isEmpty()) return "";
        String noHex = STRIP_HEX_COLOR.matcher(input).replaceAll("");
        return STRIP_LEGACY_COLOR.matcher(noHex).replaceAll("");
    }

    public static ParseResult parseRulesWithErrors(String content) {
        List<ScriptRule> out = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return new ParseResult(out, errors);
        }
        String[] lines = content.split("\\R");
        for (int idx = 0; idx < lines.length; idx++) {
            int lineNo = idx + 1;
            String line = lines[idx].trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;

            int arrow = line.indexOf("->");
            if (arrow < 0) {
                errors.add("Line " + lineNo + ": missing '->'");
                continue;
            }

            String lhs = line.substring(0, arrow).trim();
            String rhs = line.substring(arrow + 2).trim();

            List<RuleAction> actions = new ArrayList<>();
            for (String act : rhs.split(";")) {
                String t = act.trim();
                if (t.isEmpty()) continue;
                int sp = t.indexOf(' ');
                if (sp > 0) {
                    actions.add(new RuleAction(t.substring(0, sp).trim().toLowerCase(Locale.ROOT), t.substring(sp + 1).trim()));
                } else {
                    actions.add(new RuleAction(t.toLowerCase(Locale.ROOT), ""));
                }
            }
            if (actions.isEmpty()) {
                errors.add("Line " + lineNo + ": no actions after '->'");
                continue;
            }

            TriggerType trigger = TriggerType.TICK;
            int interval = 20;
            int cooldown = 0;
            ChatMatchMode chatMode = ChatMatchMode.ANY;
            String chatPattern = "";
            Pattern compiledChatPattern = null;
            String rest = lhs;
            String lowRest = rest.toLowerCase(Locale.ROOT);

            if (lowRest.equals("every") || lowRest.startsWith("every ")) {
                String after = rest.length() > 5 ? rest.substring(5).trim() : "";
                int sp = after.indexOf(' ');
                String numTok = sp > 0 ? after.substring(0, sp) : after;
                try {
                    interval = Integer.parseInt(numTok);
                    if (interval < 1) {
                        errors.add("Line " + lineNo + ": 'every' interval must be >= 1");
                        continue;
                    }
                    rest = sp > 0 ? after.substring(sp + 1).trim() : "";
                } catch (NumberFormatException e) {
                    errors.add("Line " + lineNo + ": invalid 'every' interval '" + numTok + "'");
                    continue;
                }
            } else if (matchesKeywordPrefix(lowRest, "on_totem_pop")) {
                trigger = TriggerType.ON_TOTEM_POP;
                rest = rest.substring("on_totem_pop".length()).trim();
            } else if (matchesKeywordPrefix(lowRest, "on_hurt")) {
                trigger = TriggerType.ON_HURT;
                cooldown = 5;
                rest = rest.substring("on_hurt".length()).trim();
            } else if (matchesKeywordPrefix(lowRest, "on_kill")) {
                trigger = TriggerType.ON_KILL;
                rest = rest.substring("on_kill".length()).trim();
            } else if (matchesKeywordPrefix(lowRest, "on_chat")) {
                trigger = TriggerType.ON_CHAT;
                cooldown = 5;
                rest = rest.substring("on_chat".length()).trim();
            } else if (lowRest.startsWith("on_")) {
                int sp = rest.indexOf(' ');
                String badTrig = sp > 0 ? rest.substring(0, sp) : rest;
                errors.add("Line " + lineNo + ": unknown trigger '" + badTrig + "'");
                continue;
            }

            lowRest = rest.toLowerCase(Locale.ROOT);
            if (trigger == TriggerType.ON_CHAT) {
                if (matchesKeywordPrefix(lowRest, "contains")) {
                    chatMode = ChatMatchMode.CONTAINS;
                    String after = rest.substring("contains".length()).trim();
                    ParsedToken tok = extractTokenOrQuoted(after);
                    if (tok == null || tok.value().isEmpty()) {
                        errors.add("Line " + lineNo + ": 'on_chat contains' requires text");
                        continue;
                    }
                    chatPattern = tok.value();
                    rest = tok.rest();
                } else if (matchesKeywordPrefix(lowRest, "regex")) {
                    chatMode = ChatMatchMode.REGEX;
                    String after = rest.substring("regex".length()).trim();
                    ParsedToken tok = extractTokenOrQuoted(after);
                    if (tok == null || tok.value().isEmpty()) {
                        errors.add("Line " + lineNo + ": 'on_chat regex' requires pattern");
                        continue;
                    }
                    chatPattern = tok.value();
                    try {
                        compiledChatPattern = Pattern.compile(chatPattern);
                    } catch (PatternSyntaxException pse) {
                        errors.add("Line " + lineNo + ": invalid regex (" + pse.getDescription() + ")");
                        continue;
                    }
                    rest = tok.rest();
                }
                lowRest = rest.toLowerCase(Locale.ROOT);
            }

            if (matchesKeywordPrefix(lowRest, "cooldown")) {
                String after = rest.substring("cooldown".length()).trim();
                int sp = after.indexOf(' ');
                String numTok = sp > 0 ? after.substring(0, sp) : after;
                try {
                    cooldown = Math.max(0, Integer.parseInt(numTok));
                    rest = sp > 0 ? after.substring(sp + 1).trim() : "";
                    lowRest = rest.toLowerCase(Locale.ROOT);
                } catch (NumberFormatException e) {
                    errors.add("Line " + lineNo + ": invalid cooldown '" + numTok + "'");
                    continue;
                }
            }

            String cond = "always";
            if (matchesKeywordPrefix(lowRest, "if")) {
                cond = rest.substring(2).trim();
                if (cond.isEmpty()) {
                    errors.add("Line " + lineNo + ": missing condition after 'if'");
                    continue;
                }
            } else if (!rest.isEmpty() && !"always".equalsIgnoreCase(rest)) {
                cond = rest;
            }

            String condError = validateConditionSyntax(cond);
            if (condError != null) {
                errors.add("Line " + lineNo + ": " + condError);
                continue;
            }

            out.add(new ScriptRule(trigger, interval, cooldown, chatMode, chatPattern, compiledChatPattern, cond, actions, lineNo));
        }
        return new ParseResult(out, errors);
    }

    private static boolean matchesKeywordPrefix(String lower, String keyword) {
        if (!lower.startsWith(keyword)) return false;
        return lower.length() == keyword.length() || Character.isWhitespace(lower.charAt(keyword.length()));
    }

    private record ParsedToken(String value, String rest) {
    }

    private static ParsedToken extractTokenOrQuoted(String input) {
        if (input == null || input.isEmpty()) return null;
        char first = input.charAt(0);
        if (first == '"' || first == '\'') {
            StringBuilder sb = new StringBuilder();
            boolean escaped = false;
            for (int i = 1; i < input.length(); i++) {
                char c = input.charAt(i);
                if (escaped) {
                    if (c == '\\' || c == first) {
                        sb.append(c);
                    } else {
                        sb.append('\\').append(c);
                    }
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == first) {
                    return new ParsedToken(sb.toString(), input.substring(i + 1).trim());
                } else {
                    sb.append(c);
                }
            }
            if (escaped) {
                sb.append('\\');
            }
            return null;
        }
        // Unquoted: stop before 'cooldown' or 'if' keyword if present, otherwise first space
        String[] parts = input.split("\\s+", 2);
        return new ParsedToken(parts[0], parts.length > 1 ? parts[1].trim() : "");
    }

    private static String validateConditionSyntax(String cond) {
        if (cond == null || cond.isBlank()) return null;
        String low = cond.toLowerCase(Locale.ROOT).trim();
        if ("always".equals(low) || "self".equals(low) || "enemy".equals(low) || "other".equals(low)) {
            return null;
        }
        if (low.startsWith("hp <")) {
            try {
                Float.parseFloat(low.substring(4).trim());
                return null;
            } catch (NumberFormatException e) {
                return "invalid number in 'hp <'";
            }
        }
        if (low.startsWith("hp >")) {
            try {
                Float.parseFloat(low.substring(4).trim());
                return null;
            } catch (NumberFormatException e) {
                return "invalid number in 'hp >'";
            }
        }
        if (low.startsWith("hurt >")) {
            try {
                Integer.parseInt(low.substring(6).trim());
                return null;
            } catch (NumberFormatException e) {
                return "invalid integer in 'hurt >'";
            }
        }
        if (low.startsWith("on ") && !cond.substring(3).trim().isEmpty()) return null;
        if (low.startsWith("off ") && !cond.substring(4).trim().isEmpty()) return null;
        if (low.startsWith("target ") && !cond.substring(7).trim().isEmpty()) return null;
        return "unknown condition '" + cond + "'";
    }

    public static boolean evaluateTrigger(ScriptRule rule, TriggerType trigger, EventContext ctx, Minecraft mc) {
        if (rule == null || rule.trigger() != trigger) return false;
        EventContext safeCtx = ctx != null ? ctx : EventContext.EMPTY;
        if (trigger == TriggerType.ON_CHAT) {
            String msg = safeCtx.message() != null ? safeCtx.message() : "";
            switch (rule.chatMatchMode()) {
                case ANY -> {
                }
                case CONTAINS -> {
                    if (rule.chatPattern() == null || rule.chatPattern().isEmpty()) return false;
                    if (!msg.toLowerCase(Locale.ROOT).contains(rule.chatPattern().toLowerCase(Locale.ROOT))) {
                        return false;
                    }
                }
                case REGEX -> {
                    if (rule.compiledChatPattern() == null || !rule.compiledChatPattern().matcher(msg).find()) {
                        return false;
                    }
                }
            }
        }
        return evaluateCondition(mc, rule.condition(), safeCtx);
    }

    private static boolean evaluateCondition(Minecraft mc, String cond, EventContext ctx) {
        if (cond == null || cond.isBlank() || "always".equalsIgnoreCase(cond)) return true;
        String low = cond.toLowerCase(Locale.ROOT).trim();
        EventContext safeCtx = ctx != null ? ctx : EventContext.EMPTY;
        try {
            if ("self".equals(low)) {
                return safeCtx.selfPop();
            }
            if ("enemy".equals(low) || "other".equals(low)) {
                return !safeCtx.selfPop();
            }
            if (low.startsWith("target ")) {
                String sub = cond.substring(7).trim().toLowerCase(Locale.ROOT);
                return !sub.isEmpty() && safeCtx.target() != null
                        && safeCtx.target().toLowerCase(Locale.ROOT).contains(sub);
            }
            if (low.startsWith("hp <")) {
                float val = Float.parseFloat(low.substring(4).trim());
                float hp = resolveHealth(mc, safeCtx);
                return hp >= 0.0f && hp < val;
            }
            if (low.startsWith("hp >")) {
                float val = Float.parseFloat(low.substring(4).trim());
                float hp = resolveHealth(mc, safeCtx);
                return hp >= 0.0f && hp > val;
            }
            if (low.startsWith("hurt >")) {
                int val = Integer.parseInt(low.substring(6).trim());
                return mc != null && mc.player != null && mc.player.hurtTime > val;
            }
            if (low.startsWith("on ")) {
                Module m = findModule(cond.substring(3).trim());
                return m != null && m.isEnabled();
            }
            if (low.startsWith("off ")) {
                Module m = findModule(cond.substring(4).trim());
                return m != null && !m.isEnabled();
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    private static float resolveHealth(Minecraft mc, EventContext ctx) {
        if (ctx != null && ctx.health() >= 0.0f) {
            return ctx.health();
        }
        if (mc != null && mc.player != null) {
            return mc.player.getHealth() + mc.player.getAbsorptionAmount();
        }
        return -1.0f;
    }

    public static String formatPlaceholders(String template, Minecraft mc, EventContext ctx) {
        if (template == null || template.isEmpty()) return "";
        EventContext safeCtx = ctx != null ? ctx : EventContext.EMPTY;
        String player = (mc != null && mc.player != null && mc.player.getName() != null)
                ? mc.player.getName().getString() : "Player";
        float hpVal = resolveHealth(mc, safeCtx);
        String hpStr = hpVal >= 0.0f ? String.format(Locale.ROOT, "%.1f", hpVal) : "20.0";
        String target = safeCtx.target() != null ? safeCtx.target() : "";
        String msg = safeCtx.message() != null ? safeCtx.message() : "";
        String dmg = safeCtx.damageSource() != null ? safeCtx.damageSource() : "";
        String selfPop = String.valueOf(safeCtx.selfPop());

        return template
                .replace("{player}", player)
                .replace("{hp}", hpStr)
                .replace("{target}", target)
                .replace("{message}", msg)
                .replace("{damage_source}", dmg)
                .replace("{self_pop}", selfPop);
    }

    private static void executeActions(Minecraft mc, List<RuleAction> actions, EventContext ctx) {
        for (RuleAction a : actions) {
            if (PanicModule.isPanicActive()) return;
            String arg = formatPlaceholders(a.arg(), mc, ctx);
            switch (a.verb()) {
                case "toggle" -> {
                    Module m = findModule(arg);
                    if (m != null) m.toggle();
                }
                case "enable" -> {
                    Module m = findModule(arg);
                    if (m != null && !m.isEnabled()) m.setEnabled(true);
                }
                case "disable" -> {
                    Module m = findModule(arg);
                    if (m != null && m.isEnabled()) m.setEnabled(false);
                }
                case "notify" -> ChatUtils.sendClientMessage("§d[Script] §f" + arg);
                case "toast" -> {
                    String title = "Script";
                    String body = arg;
                    int sep = arg.indexOf('|');
                    if (sep > 0) {
                        title = arg.substring(0, sep).trim();
                        body = arg.substring(sep + 1).trim();
                    }
                    HudAlertBus.getInstance().addCustomAlert(title, body, true);
                }
                case "cmd" -> {
                    String pfx = CommandManager.getInstance().getPrefix();
                    String line = arg.startsWith(pfx) ? arg : (pfx + arg);
                    CommandManager.getInstance().executeCommands(line, new CallbackInfo("script", true));
                }
                case "chat" -> {
                    if (mc != null && mc.player != null && mc.player.connection != null && !arg.isBlank()) {
                        if (arg.startsWith("/")) {
                            mc.player.connection.sendCommand(arg.substring(1));
                        } else {
                            mc.player.connection.sendChat(arg);
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    private static Module findModule(String name) {
        for (Module m : ModuleManager.getInstance().getModules()) {
            if (m.getName().equalsIgnoreCase(name)) return m;
        }
        return null;
    }
}
