package dev.opticumeclient.client.friend;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.opticumeclient.client.util.AtomicFileWriter;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.io.File;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class FriendManager {
    private static final FriendManager INSTANCE = new FriendManager();
    private final Set<String> friends = new HashSet<>();
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private File friendsFile;
    private String cachedGameDirPath;
    private boolean loaded = false;

    private FriendManager() {
    }

    public static FriendManager getInstance() {
        return INSTANCE;
    }

    public synchronized void resetForTests() {
        loaded = false;
        friendsFile = null;
        cachedGameDirPath = null;
        friends.clear();
    }

    private synchronized void ensureLoaded() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (loaded && resolvedPath.equals(cachedGameDirPath)) {
            return;
        }
        cachedGameDirPath = resolvedPath;
        loaded = true;
        resolveFriendsFile(gameDir);
        friends.clear();
        readFromDisk();
    }

    private void ensureFileOnly() {
        Minecraft mc = Minecraft.getInstance();
        File gameDir = AtomicFileWriter.resolveGameDir(mc != null ? mc.gameDirectory : null);
        String resolvedPath = gameDir.getAbsolutePath();
        if (friendsFile != null && resolvedPath.equals(cachedGameDirPath)) {
            File parent = friendsFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            return;
        }
        cachedGameDirPath = resolvedPath;
        resolveFriendsFile(gameDir);
    }

    private void resolveFriendsFile(File gameDir) {
        File dir = new File(gameDir, "opticumeclient");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        friendsFile = new File(dir, "friends.json");
        if (!friendsFile.exists()) {
            File legacyFile = new File(gameDir, "config/optimusprime/friends.json");
            if (legacyFile.exists()) {
                try {
                    Files.copy(legacyFile.toPath(), friendsFile.toPath());
                } catch (Exception ignored) {
                }
            }
        }
    }

    public synchronized boolean isFriend(String name) {
        if (name == null) return false;
        ensureLoaded();
        return friends.contains(name.toLowerCase().trim());
    }

    public boolean isFriend(Entity entity) {
        if (entity instanceof Player player) {
            return isFriend(player.getName().getString());
        }
        return false;
    }

    public synchronized boolean addFriend(String name) {
        if (name == null || name.isBlank()) return false;
        ensureLoaded();
        boolean added = friends.add(name.toLowerCase().trim());
        if (added) {
            save();
            sendFeedback("§a[OpticumeClient] §fAdded §b" + name + " §fto friends list.");
        }
        return added;
    }

    public synchronized boolean removeFriend(String name) {
        if (name == null || name.isBlank()) return false;
        ensureLoaded();
        boolean removed = friends.remove(name.toLowerCase().trim());
        if (removed) {
            save();
            sendFeedback("§c[OpticumeClient] §fRemoved §e" + name + " §ffrom friends list.");
        }
        return removed;
    }

    public synchronized void toggleFriend(String name) {
        if (isFriend(name)) {
            removeFriend(name);
        } else {
            addFriend(name);
        }
    }

    public synchronized Set<String> getFriends() {
        ensureLoaded();
        return Collections.unmodifiableSet(new HashSet<>(friends));
    }

    public synchronized int clearFriends() {
        ensureLoaded();
        int count = friends.size();
        if (count > 0) {
            friends.clear();
            save();
        }
        return count;
    }

    public synchronized void load() {
        ensureFileOnly();
        loaded = true;
        friends.clear();
        readFromDisk();
    }

    private void readFromDisk() {
        if (friendsFile != null && friendsFile.exists()) {
            try (Reader reader = Files.newBufferedReader(friendsFile.toPath(), StandardCharsets.UTF_8)) {
                Type type = new TypeToken<Set<String>>() {}.getType();
                Set<String> loadedSet = gson.fromJson(reader, type);
                if (loadedSet != null) {
                    for (String s : loadedSet) {
                        if (s != null) {
                            friends.add(s.toLowerCase().trim());
                        }
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public synchronized void save() {
        ensureFileOnly();
        try {
            AtomicFileWriter.writeUtf8(friendsFile, writer -> gson.toJson(friends, writer));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void sendFeedback(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(message));
        }
    }
}
