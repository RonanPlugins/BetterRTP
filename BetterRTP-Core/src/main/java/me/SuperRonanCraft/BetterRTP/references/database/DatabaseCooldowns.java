package me.SuperRonanCraft.BetterRTP.references.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.World;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownData;

public class DatabaseCooldowns extends SQLite {

    public DatabaseCooldowns() {
        super(DATABASE_TYPE.COOLDOWN);
    }

    @Override
    public List<String> getTables() {
        List<String> list = new ArrayList<>();

        // Ignore loaded world names if cooldowns are disabled
        if (!isShared() && !BetterRTP.getInstance().getCooldowns().isEnabled())
            return list;

        // One remote table uses world + UUID as its key; SQLite retains existing per-world tables.
        if (isRemote()) {
            list.add("Cooldowns");
            return list;
        }

        // Get list of disabled worlds and ensure list isn't null
        List<String> disabledWorlds = BetterRTP.getInstance().getRTP().getDisabledWorlds();
        if (disabledWorlds == null) disabledWorlds = new ArrayList<>();

        // Create tables for every loaded world that is not disabled.
        for (World world : Bukkit.getWorlds()) {
            if (!disabledWorlds.contains(world.getName()))
                list.add(world.getName());
        }

        return list;
    }

    public enum COLUMNS {
        UUID("uuid", "varchar(32) PRIMARY KEY"),
        //COOLDOWN DATA
        COOLDOWN_DATE("date", "long"),
        //USES("uses", "integer"),
        ;

        public final String name;
        public final String type;

        COLUMNS(String name, String type) {
            this.name = name;
            this.type = type;
        }
    }

    private String playerFilter() {
        return identifier(COLUMNS.UUID.name) + " = ?" + (isRemote() ? " AND " + identifier("world") + " = ?" : "");
    }

    private List<Object> playerKey(UUID uuid, String worldName) {
        List<Object> params = new ArrayList<>();
        params.add(uuid.toString());
        if (isRemote()) params.add(worldName);
        return params;
    }

    public void removePlayer(UUID uuid, World world) {
        String worldName = world.getName();
        if (isShared()) {
            BetterRTP.getInstance().getDatabaseHandler().getSharedCooldowns().reset(uuid, worldName, true);
            return;
        }
        SQLiteExecutor.EXECUTOR.execute(() ->
                sqlUpdate("DELETE FROM " + table(worldName) + " WHERE " + playerFilter(), playerKey(uuid, worldName)));
    }

    public CooldownData getCooldown(UUID uuid, World world) {
        try {
            return getCooldownChecked(uuid, world);
        } catch (SQLException ex) {
            logFailure(Errors.sqlConnectionExecute(), ex);
            return null;
        }
    }

    public CooldownData getCooldownChecked(UUID uuid, World world) throws SQLException {
        String worldName = world.getName();
        return await(() -> {
            if (!isLoaded()) throw new SQLException("Cooldown database is not ready.");
            if (!isRemote() && !tables.contains(worldName)) return null;
            try (Connection conn = getSQLConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + table(worldName)
                         + " WHERE " + playerFilter())) {
                ps.setString(1, uuid.toString());
                if (isRemote()) ps.setString(2, worldName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return new CooldownData(uuid, rs.getLong(COLUMNS.COOLDOWN_DATE.name));
                }
            }
            return null;
        });
    }

    /** Fetch all of a player's remote world cooldowns with one round trip. */
    public Map<World, CooldownData> loadCooldownsChecked(UUID uuid, List<World> worlds) throws SQLException {
        Map<World, CooldownData> result = new HashMap<>();
        if (!isRemote()) {
            for (World world : worlds) {
                CooldownData cooldown = getCooldownChecked(uuid, world);
                if (cooldown != null) result.put(world, cooldown);
            }
            return result;
        }

        Map<String, World> byName = new HashMap<>();
        for (World world : worlds) byName.put(world.getName(), world);
        return await(() -> {
            if (!isLoaded()) throw new SQLException("Cooldown database is not ready.");
            try (Connection conn = getSQLConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT " + identifier("world") + ", "
                         + identifier(COLUMNS.COOLDOWN_DATE.name) + " FROM " + table("Cooldowns")
                         + " WHERE " + identifier(COLUMNS.UUID.name) + " = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        World world = byName.get(rs.getString("world"));
                        if (world != null)
                            result.put(world, new CooldownData(uuid, rs.getLong(COLUMNS.COOLDOWN_DATE.name)));
                    }
                }
            }
            return result;
        });
    }

    public void setCooldown(World world, CooldownData data) {
        String worldName = world.getName();
        UUID uuid = data.getUuid();
        long time = data.getTime();
        if (isShared()) {
            BetterRTP.getInstance().getDatabaseHandler().getSharedCooldowns().setWorldCooldown(uuid, worldName, time);
            return;
        }
        SQLiteExecutor.EXECUTOR.execute(() -> {
            String sql = replaceInto() + table(worldName) + " ("
                    + identifier(COLUMNS.UUID.name) + (isRemote() ? ", " + identifier("world") : "")
                    + ", " + identifier(COLUMNS.COOLDOWN_DATE.name) + ") VALUES("
                    + (isRemote() ? "?, ?, ?" : "?, ?") + ")";
            List<Object> params = playerKey(uuid, worldName);
            params.add(time);
            sqlUpdate(sql, params);
        });
    }
}
