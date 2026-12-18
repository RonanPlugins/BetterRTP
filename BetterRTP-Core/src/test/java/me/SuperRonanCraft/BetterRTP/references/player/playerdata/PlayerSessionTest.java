package me.SuperRonanCraft.BetterRTP.references.player.playerdata;

import me.SuperRonanCraft.BetterRTP.references.database.DatabasePlayers;
import me.SuperRonanCraft.BetterRTP.references.database.SQLiteExecutor;
import org.bukkit.entity.Player;
import org.junit.Test;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class PlayerSessionTest {
    private Player player(UUID id) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getUniqueId")) return id;
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("equals")) return proxy == args[0];
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test public void deferredLookupAndLoadCannotRestoreDepartedSession() {
        PlayerDataManager manager = new PlayerDataManager();
        Player player = player(UUID.randomUUID());
        PlayerData session = manager.startSession(player);
        manager.clear(player);
        assertNull(manager.getData(player));
        manager.applyIfCurrent(session, data -> fail("Departed session was updated"));
        assertNull(manager.getData(player.getUniqueId()));
    }

    @Test public void oldCallbacksAndQuitCannotAffectReconnect() {
        PlayerDataManager manager = new PlayerDataManager();
        UUID id = UUID.randomUUID();
        Player oldPlayer = player(id), newPlayer = player(id);
        PlayerData old = manager.startSession(oldPlayer);
        manager.clear(oldPlayer);
        PlayerData current = manager.startSession(newPlayer);
        manager.applyIfCurrent(old, data -> data.setRtpCount(99));
        manager.clear(oldPlayer);
        assertNull(manager.getData(oldPlayer));
        assertSame(current, manager.getData(newPlayer));
        assertSame(newPlayer, current.player);
        assertEquals(0, current.getRtpCount());
    }

    @Test public void reloadInvalidatesOldLoadEvenForSamePlayerObject() {
        PlayerDataManager manager = new PlayerDataManager();
        Player player = player(UUID.randomUUID());
        PlayerData old = manager.startSession(player);
        manager.clear();
        PlayerData current = manager.startSession(player);
        manager.applyIfCurrent(old, data -> fail("Old reload generation was updated"));
        manager.applyIfCurrent(current, data -> data.setRtpCount(7));
        assertEquals(7, current.getRtpCount());
    }

    @Test public void pendingSaveKeepsCapturedValuesAfterMutationAndQuit() {
        PlayerDataManager manager = new PlayerDataManager();
        Player player = player(UUID.randomUUID());
        PlayerData data = manager.startSession(player);
        data.setRtpCount(12);
        data.setGlobalCooldown(123456L);
        DatabasePlayers.Snapshot pending = DatabasePlayers.Snapshot.capture(data);
        data.setRtpCount(0);
        data.setGlobalCooldown(0);
        manager.clear(player);
        assertEquals(player.getUniqueId(), pending.uuid);
        assertEquals(12, pending.count);
        assertEquals(123456L, pending.cooldown);
        assertNull(manager.getData(player));
    }

    @Test public void deferredDatabaseWriterUsesSnapshotAfterQuit() throws Exception {
        PlayerDataManager manager = new PlayerDataManager();
        Player player = player(UUID.randomUUID());
        PlayerData data = manager.startSession(player);
        data.setRtpCount(23);
        data.setGlobalCooldown(987654L);

        Class.forName("org.sqlite.JDBC");
        Path file = Files.createTempFile("betterrtp-player-session-", ".db");
        String url = "jdbc:sqlite:" + file.toAbsolutePath();
        try {
            // Use a real database without depending on a Bukkit plugin instance.
            try (Connection connection = DriverManager.getConnection(url);
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate("CREATE TABLE Players (uuid varchar(32) PRIMARY KEY, count long, last_rtp_date long)");
            }
            DatabasePlayers database = new DatabasePlayers() {
                @Override public Connection getSQLConnection() {
                    try {
                        return DriverManager.getConnection(url);
                    } catch (SQLException ex) {
                        throw new IllegalStateException("Could not open test database", ex);
                    }
                }
            };
            CountDownLatch release = new CountDownLatch(1);
            ExecutorService executor = SQLiteExecutor.EXECUTOR;
            executor.submit(() -> {
                try { release.await(5, TimeUnit.SECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            });
            try {
                database.setData(data);
                data.setRtpCount(0);
                data.setGlobalCooldown(0);
                manager.clear(player);
            } finally {
                release.countDown();
            }
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);

            try (Connection connection = DriverManager.getConnection(url);
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT count, last_rtp_date FROM Players WHERE uuid = ?")) {
                statement.setString(1, player.getUniqueId().toString());
                try (ResultSet persisted = statement.executeQuery()) {
                    assertTrue("Deferred player snapshot was not persisted", persisted.next());
                    assertEquals(23, persisted.getInt("count"));
                    assertEquals(987654L, persisted.getLong("last_rtp_date"));
                }
            }
            assertNull(manager.getData(player));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test public void lookupNeverCreatesSessionAndAcceptsNull() {
        PlayerDataManager manager = new PlayerDataManager();
        assertNull(manager.getData((Player) null));
        assertNull(manager.getData(player(UUID.randomUUID())));
    }
}
