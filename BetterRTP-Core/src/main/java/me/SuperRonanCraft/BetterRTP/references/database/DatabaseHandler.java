package me.SuperRonanCraft.BetterRTP.references.database;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;

public class DatabaseHandler {

    @Getter private final DatabasePlayers databasePlayers = new DatabasePlayers();
    @Getter private final DatabaseCooldowns databaseCooldowns = new DatabaseCooldowns();
    @Getter private final DatabaseQueue databaseQueue = new DatabaseQueue();
    @Getter private final DatabaseChunkData databaseChunks = new DatabaseChunkData();

    private DatabaseStorage storage;
    private SharedCooldownStore sharedCooldowns;

    /** Storage settings stay fixed for the lifetime of this enabled plugin. */
    public void configure() {
        storage = DatabaseStorage.load(BetterRTP.getInstance());
        sharedCooldowns = storage.isShared() ? new SharedCooldownStore(this, storage) : null;
        BetterRTP.debug("Database backend: " + storage.dialect.name() + (storage.isShared() ? " (shared cooldown group: " + storage.sharedGroup + ")" : ""));
    }

    DatabaseStorage getStorage() {
        return storage;
    }

    public boolean isRemote() {
        return storage.dialect == SqlDialect.MYSQL;
    }

    public boolean isSharedCooldowns() {
        return sharedCooldowns != null;
    }

    public SharedCooldownStore getSharedCooldowns() {
        return sharedCooldowns;
    }

    public void load() {
        databasePlayers.load();
        databaseCooldowns.load();
        databaseQueue.load();
        databaseChunks.load();
    }

    public static DatabasePlayers getPlayers() {
        return BetterRTP.getInstance().getDatabaseHandler().getDatabasePlayers();
    }

    public static DatabaseCooldowns getCooldowns() {
        return BetterRTP.getInstance().getDatabaseHandler().getDatabaseCooldowns();
    }

    public static DatabaseQueue getQueue() {
        return BetterRTP.getInstance().getDatabaseHandler().getDatabaseQueue();
    }

    //public static DatabaseChunkData getChunks() {
    //    return BetterRTP.getInstance().getDatabaseHandler().getDatabaseChunks();
    //}

}
