package dev.opticumeclient.client.bots;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.login.LoginProtocols;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

public final class BotConnectionUtil {
    private BotConnectionUtil() {
    }

    public static void connectBot(BotSession session, String serverAddress) {
        final Minecraft client = Minecraft.getInstance();

        Thread thread = new Thread(() -> {
            Connection connection = null;
            try {
                ServerAddress address = ServerAddress.parseString(serverAddress);
                Optional<InetSocketAddress> resolved = ServerNameResolver.DEFAULT.resolveAddress(address)
                        .map(ResolvedServerAddress::asInetSocketAddress);
                if (resolved.isEmpty()) {
                    fail(session, "Сервер не найден: " + serverAddress);
                    return;
                }
                InetSocketAddress inet = resolved.get();

                connection = new Connection(PacketFlow.CLIENTBOUND);
                ((IBotConnection) (Object) connection).opticume$setBotSession(session);

                ChannelFuture future = Connection.connect(
                        inet,
                        EventLoopGroupHolder.remote(client.options.useNativeTransport()),
                        connection
                );
                future.syncUninterruptibly();

                GameProfile profile = createOfflineProfile(session.getName());
                ServerData serverData = new ServerData(session.getName(), serverAddress, ServerData.Type.OTHER);
                ClientHandshakePacketListenerImpl handshakeHandler = new ClientHandshakePacketListenerImpl(
                        connection,
                        client,
                        serverData,
                        null,
                        false,
                        null,
                        text -> {
                        },
                        new LevelLoadTracker(),
                        null
                );

                synchronized (session) {
                    if (session.getState() != SessionState.CONNECTING) {
                        connection.disconnect(Component.literal("Cancelled"));
                        return;
                    }
                    session.setConnection(connection);
                    BotSessionManager.getInstance().registerBotListener(handshakeHandler, session);
                    connection.initiateServerboundPlayConnection(
                            address.getHost(),
                            address.getPort(),
                            LoginProtocols.SERVERBOUND,
                            LoginProtocols.CLIENTBOUND,
                            handshakeHandler,
                            false
                    );
                    connection.send(new ServerboundHelloPacket(profile.name(), profile.id()));
                }
            } catch (Exception e) {
                if (connection != null) {
                    try {
                        if (connection.isConnected()) {
                            connection.disconnect(Component.literal("Error"));
                        }
                    } catch (Throwable ignored) {
                    }
                    synchronized (session) {
                        if (session.getConnection() == connection) {
                            session.setConnection(null);
                        }
                    }
                }
                fail(session, "Ошибка подключения: " + e.getMessage());
            }
        }, "Opticume-Bot-Connector-" + session.getName());

        thread.setDaemon(true);
        thread.start();
    }

    private static void fail(BotSession session, String reason) {
        synchronized (session) {
            if (session.getState() == SessionState.DISCONNECTED) {
                return;
            }
            session.setState(SessionState.ERROR);
            session.setDisconnectReason(reason);
        }
        Minecraft.getInstance().execute(() -> BotSessionManager.getInstance().onConnectFailed(session));
    }

    private static GameProfile createOfflineProfile(String name) {
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        return new GameProfile(uuid, name);
    }
}
