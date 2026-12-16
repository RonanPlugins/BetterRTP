package me.SuperRonanCraft.BetterRTP.references.database;

import lombok.Getter;
import lombok.NonNull;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.RTPBounds;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueGenerator;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueHandler;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import org.bukkit.Location;
import org.bukkit.World;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Level;

public class DatabaseQueue extends SQLite {

    public DatabaseQueue() {
        super(DATABASE_TYPE.QUEUE);
    }

    @Override
    public List<String> getTables() {
        List<String> list = new ArrayList<>();
        list.add("Queue");
        return list;
    }

    public enum COLUMNS {
        ID("id", "integer PRIMARY KEY AUTOINCREMENT"),
        //Location Data
        X("x", "long"),
        Z("z", "long"),
        WORLD("world", "varchar(32)"),
        GENERATED("generated", "long")
        ;

        public final String name;
        public final String type;

        COLUMNS(String name, String type) {
            this.name = name;
            this.type = type;
        }
    }

    @Override public void load() {
        if (QueueHandler.isEnabled())
            super.load();
    }

    public List<QueueData> getInRange(QueueRangeData range) {
        final List<QueueData> queueDataList = new ArrayList<>();
        if (!range.bounds.isValid()) return queueDataList;
        try {
            SQLiteExecutor.EXECUTOR.submit(() -> {
                Connection conn = null;
                PreparedStatement ps = null;
                ResultSet rs = null;
                try {
                    conn = getSQLConnection();
                    ps = conn.prepareStatement("SELECT * FROM " + quoteIdentifier(tables.get(0)) + " WHERE "
                            + COLUMNS.WORLD.name + " = ? AND "
                            + COLUMNS.X.name + " BETWEEN ? AND ?"
                            + " AND " + COLUMNS.Z.name + " BETWEEN ? AND ?"
                            + " ORDER BY RANDOM()"
                    );
                    ps.setString(1, range.getWorld().getName());
                    ps.setInt(2, range.getXLow());
                    ps.setInt(3, range.getXHigh());
                    ps.setInt(4, range.getZLow());
                    ps.setInt(5, range.getZHigh());
                    rs = ps.executeQuery();
                    // Apply the exact shape before limiting the result, not after taking a random SQL subset.
                    while (queueDataList.size() <= QueueGenerator.queueMax && rs.next()) {
                        long x = rs.getLong(COLUMNS.X.name);
                        long z = rs.getLong(COLUMNS.Z.name);
                        if (!range.bounds.contains(x, z)) continue;
                        int id = rs.getInt(COLUMNS.ID.name);
                        long generated = rs.getLong(COLUMNS.GENERATED.name);
                        queueDataList.add(new QueueData(new Location(range.getWorld(), x, 69, z), generated, id));
                    }
                } catch (SQLException ex) {
                    BetterRTP.getInstance().getLogger().log(Level.SEVERE, Errors.sqlConnectionExecute(), ex);
                } finally {
                    close(ps, rs, conn);
                }
            }).get();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return queueDataList;
    }

    //Set a queue to save
    public QueueData addQueue(Location loc) {
        try {
            return SQLiteExecutor.EXECUTOR.submit(() -> {
                String sql = "INSERT INTO " + quoteIdentifier(tables.get(0)) + " ("
                        + COLUMNS.X.name + ", "
                        + COLUMNS.Z.name + ", "
                        + COLUMNS.WORLD.name + ", "
                        + COLUMNS.GENERATED.name + ") VALUES(?, ?, ?, ?)";
                List<Object> params = new ArrayList<Object>() {{
                    add(loc.getBlockX());
                    add(loc.getBlockZ());
                    add(loc.getWorld().getName());
                    add(System.currentTimeMillis());
                }};
                int database_id = createQueue(sql, params);
                return database_id >= 0 ? new QueueData(loc, System.currentTimeMillis(), database_id) : null;
            }).get();
        } catch (Exception ex) {
            ex.printStackTrace();
            return null;
        }
    }

    private int createQueue(String statement, @NonNull List<Object> params) {
        Connection conn = null;
        PreparedStatement ps = null;
        int id = -1;
        try {
            conn = getSQLConnection();
            ps = conn.prepareStatement(statement, Statement.RETURN_GENERATED_KEYS);
            Iterator<Object> it = params.iterator();
            int paramIndex = 1;
            while (it.hasNext()) {
                ps.setObject(paramIndex, it.next());
                paramIndex++;
            }
            ps.executeUpdate();
            ResultSet rs = ps.getGeneratedKeys();
            if (rs.next()) {
                id = rs.getInt(1);
            }
        } catch (SQLException ex) {
            BetterRTP.getInstance().getLogger().log(Level.SEVERE, Errors.sqlConnectionExecute(), ex);
        } finally {
            close(ps, null, conn);
        }
        return id;
    }

    public boolean removeLocation(Location loc) {
        try {
            return SQLiteExecutor.EXECUTOR.submit(() -> {
                String sql = "DELETE FROM " + quoteIdentifier(tables.get(0)) + " WHERE "
                        + COLUMNS.X.name + " = ? AND "
                        + COLUMNS.Z.name + " = ? AND "
                        + COLUMNS.WORLD.name + " = ?";
                List<Object> params = new ArrayList<Object>() {{
                    add(loc.getBlockX());
                    add(loc.getBlockZ());
                    add(loc.getWorld().getName());
                }};
                return sqlUpdate(sql, params);
            }).get();
        } catch (Exception ex) {
            ex.printStackTrace();
            return false;
        }
    }

    @Getter
    public static class QueueRangeData {

        int xLow, xHigh;
        int zLow, zHigh;
        World world;

        private final RTPBounds bounds;

        public QueueRangeData(RTPWorld rtpWorld) {
            this(RTPBounds.of(rtpWorld));
        }

        public QueueRangeData(RTPBounds bounds) {
            this.bounds = bounds;
            this.xLow = bounds.getXLow();
            this.xHigh = bounds.getXHigh();
            this.zLow = bounds.getZLow();
            this.zHigh = bounds.getZHigh();
            this.world = bounds.getWorld();
        }
    }
}
