package me.SuperRonanCraft.BetterRTP.versions;

import com.tcoded.folialib.FoliaLib;
import com.tcoded.folialib.impl.ServerImplementation;
import me.SuperRonanCraft.BetterRTP.BetterRTP;

public class FoliaHandler {

    private ServerImplementation SERVER_IMPLEMENTATION;
    private boolean folia;

    public void load() {
        FoliaLib library = new FoliaLib(BetterRTP.getInstance());
        this.SERVER_IMPLEMENTATION = library.getImpl();
        this.folia = library.isFolia();
    }

    public boolean isFolia() { return folia; }

    public ServerImplementation get() {
        return SERVER_IMPLEMENTATION;
    }

}
