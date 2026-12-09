package dev.opticumeclient.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.opticumeclient.client.command.impl.AutoBuyCommand;
import dev.opticumeclient.client.command.impl.BindCommand;
import dev.opticumeclient.client.command.impl.BlockEspCommand;
import dev.opticumeclient.client.command.impl.ConfigCommand;
import dev.opticumeclient.client.command.impl.FakePlayerCommand;
import dev.opticumeclient.client.command.impl.FriendCommand;
import dev.opticumeclient.client.command.impl.GpsCommand;
import dev.opticumeclient.client.command.impl.HClipCommand;
import dev.opticumeclient.client.command.impl.HelpCommand;
import dev.opticumeclient.client.command.impl.MacroCommand;
import dev.opticumeclient.client.command.impl.NeuroCommand;
import dev.opticumeclient.client.command.impl.PrefixCommand;
import dev.opticumeclient.client.command.impl.ProfilerCommand;
import dev.opticumeclient.client.command.impl.RctCommand;
import dev.opticumeclient.client.command.impl.ScriptCommand;
import dev.opticumeclient.client.command.impl.StaffCommand;
import dev.opticumeclient.client.command.impl.ToggleCommand;
import dev.opticumeclient.client.command.impl.VClipCommand;
import dev.opticumeclient.client.command.impl.WayCommand;
import dev.opticumeclient.client.util.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dispatcher for client-side {@code .} commands intercepted before chat packets are sent.
 */
public final class CommandManager {
    private static final CommandManager INSTANCE = new CommandManager();

    private final CommandDispatcher<SharedSuggestionProvider> dispatcher = new CommandDispatcher<>();
    private final List<ClientCommand> commands = new ArrayList<>();
    private ClientSuggestionProvider source;
    private boolean loaded = false;

    private CommandManager() {
    }

    public static CommandManager getInstance() {
        return INSTANCE;
    }

    public synchronized void load() {
        if (loaded) return;
        loaded = true;
        CommandDataStore.getInstance().ensureLoaded();
        register(
                new GpsCommand(),
                new RctCommand(),
                new HelpCommand(),
                new AutoBuyCommand(),
                new FriendCommand(),
                new ConfigCommand(),
                new BindCommand(),
                new ToggleCommand(),
                new PrefixCommand(),
                new MacroCommand(),
                new StaffCommand(),
                new WayCommand(),
                new VClipCommand(),
                new HClipCommand(),
                new FakePlayerCommand(),
                new BlockEspCommand(),
                new ProfilerCommand(),
                new NeuroCommand(),
                new ScriptCommand()
        );
    }

    public void register(ClientCommand... cmds) {
        for (ClientCommand cmd : cmds) {
            cmd.register(dispatcher);
            commands.add(cmd);
        }
    }

    public List<ClientCommand> getCommands() {
        return Collections.unmodifiableList(commands);
    }

    public String getPrefix() {
        return CommandDataStore.getInstance().getPrefix();
    }

    private SharedSuggestionProvider getSource() {
        if (source == null) {
            source = new ClientSuggestionProvider(null, Minecraft.getInstance(), LevelBasedPermissionSet.OWNER);
        }
        return source;
    }

    public void executeCommands(String message, CallbackInfo ci) {
        if (message == null || message.isBlank()) return;
        if (!loaded) load();

        String pfx = getPrefix();
        boolean directPrefix = message.startsWith(pfx);
        String candidate = message;
        if (!directPrefix) {
            String fixed = fixPrefixLayout(message, pfx);
            if (fixed == null) return;
            candidate = fixed;
        }

        String raw = candidate.substring(pfx.length()).trim();
        if (directPrefix) {
            raw = maybeTranslateCommandKeyword(raw);
        }

        if (!raw.isEmpty()) {
            try {
                dispatcher.execute(raw, getSource());
            } catch (CommandSyntaxException ex) {
                ChatUtils.sendError("Неверный синтаксис команды. Используй " + pfx + "help");
            }
        }
        ci.cancel();
    }

    private static boolean shouldTranslateArgs(String cmdHead) {
        if (cmdHead == null) return false;
        String lower = cmdHead.toLowerCase(java.util.Locale.ROOT);
        return lower.equals("t") || lower.equals("toggle")
                || lower.equals("b") || lower.equals("bind")
                || lower.equals("cfg") || lower.equals("config");
    }

    private String fixPrefixLayout(String message, String pfx) {
        if (message == null || pfx == null || pfx.isEmpty() || message.length() <= pfx.length()) {
            return null;
        }
        String rawPrefix = message.substring(0, pfx.length());
        String translatedPrefix = CommandFix.translateRuToEn(rawPrefix);
        if (!translatedPrefix.equals(pfx)) {
            return null;
        }
        String raw = message.substring(pfx.length()).trim();
        if (raw.isEmpty()) return null;
        int spaceIdx = raw.indexOf(' ');
        String first = spaceIdx > 0 ? raw.substring(0, spaceIdx) : raw;
        String rest = spaceIdx > 0 ? raw.substring(spaceIdx) : "";
        String translatedFirst = CommandFix.translateRuToEn(first).toLowerCase(java.util.Locale.ROOT);
        boolean changed = !rawPrefix.equals(pfx) || !translatedFirst.equals(first);
        if (changed && matchesCommandOrAlias(translatedFirst)) {
            String outRest = shouldTranslateArgs(translatedFirst) ? CommandFix.translateRuToEn(rest) : rest;
            return pfx + translatedFirst + outRest;
        }
        return null;
    }

    public String normalizeCommandToken(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        int spaceIdx = raw.indexOf(' ');
        String first = spaceIdx > 0 ? raw.substring(0, spaceIdx) : raw;
        String rest = spaceIdx > 0 ? raw.substring(spaceIdx) : "";
        String translatedFirst = CommandFix.translateRuToEn(first);
        if (!translatedFirst.equals(first) && matchesCommandOrAlias(translatedFirst)) {
            String outRest = shouldTranslateArgs(translatedFirst) ? CommandFix.translateRuToEn(rest) : rest;
            return translatedFirst + outRest;
        }
        return raw;
    }

    public String normalizeIncomingCommand(String message, String pfx) {
        if (message == null || pfx == null || pfx.isEmpty()) return null;
        String fixed = fixPrefixLayout(message, pfx);
        String eff = fixed != null ? fixed : message;
        if (!eff.startsWith(pfx)) return null;
        String raw = eff.substring(pfx.length()).trim();
        return pfx + normalizeCommandToken(raw);
    }

    private String maybeTranslateCommandKeyword(String raw) {
        return normalizeCommandToken(raw);
    }

    public boolean matchesCommandOrAlias(String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        for (ClientCommand cmd : commands) {
            if (cmd.getName().equalsIgnoreCase(candidate)) {
                return true;
            }
            for (String alias : cmd.getAliases()) {
                if (alias != null && alias.equalsIgnoreCase(candidate)) {
                    return true;
                }
            }
        }
        return false;
    }

    public String fixPrefixLayoutForTest(String message, String pfx) {
        return fixPrefixLayout(message, pfx);
    }

    public String maybeTranslateCommandKeywordForTest(String raw) {
        return maybeTranslateCommandKeyword(raw);
    }
}
