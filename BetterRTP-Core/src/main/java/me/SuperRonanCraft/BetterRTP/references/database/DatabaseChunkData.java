package me.SuperRonanCraft.BetterRTP.references.database;

import org.bukkit.Chunk;
import org.bukkit.block.Biome;

import java.util.ArrayList;
import java.util.List;

public class DatabaseChunkData extends SQLite {

    public DatabaseChunkData() {
        super(DATABASE_TYPE.CHUNK_DATA);
    }

    @Override
    public List<String> getTables() {
        List<String> list = new ArrayList<>();
        list.add("ChunkData");
        return list;
    }

    public enum COLUMNS {
        ID("id", "integer PRIMARY KEY AUTOINCREMENT"),
        //Chunk Data
        WORLD("world", "varchar(32)"),
        X("x", "long"),
        Z("z", "long"),
        BIOME("biome", "string"),
        MAX_Y("max_y", "integer"),
        ;

        public final String name;
        public final String type;

        COLUMNS(String name, String type) {
            this.name = name;
            this.type = type;
        }
    }


    public void addChunk(Chunk chunk, int maxy, Biome biome) {
        String world = chunk.getWorld().getName();
        int x = chunk.getX(), z = chunk.getZ();
        String biomeName = biome.name();
        SQLiteExecutor.EXECUTOR.execute(() -> {
            if (!isLoaded()) return;
            String pre = replaceInto();
            String sql = pre + table("ChunkData") + " ("
                    + identifier(COLUMNS.WORLD.name) + ", "
                    + identifier(COLUMNS.X.name) + ", "
                    + identifier(COLUMNS.Z.name) + ", "
                    + identifier(COLUMNS.BIOME.name) + ", "
                    + identifier(COLUMNS.MAX_Y.name) + " "
                    + ") VALUES(?, ?, ?, ?, ?)";
            List<Object> params = new ArrayList<Object>() {{
                add(world);
                add(x);
                add(z);
                add(biomeName);
                add(maxy);
            }};
            sqlUpdate(sql, params);
        });
    }

}