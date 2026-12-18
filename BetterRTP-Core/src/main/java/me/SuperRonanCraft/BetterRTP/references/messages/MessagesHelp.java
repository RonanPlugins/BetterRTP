package me.SuperRonanCraft.BetterRTP.references.messages;

import me.SuperRonanCraft.BetterRTP.references.file.FileData;

public enum MessagesHelp implements MessageData {

    PREFIX("Prefix"),
    MAIN("Main"),
    BIOME("Biome"),
    EDIT("Edit"),
    EDITOR("Editor"),
    EDITOR_SYNC("EditorSync"),
    HELP("Help"),
    INFO("Info"),
    PLAYER("Player"),
    RELOAD("Reload"),
    RESET_LIMIT("ResetLimit"),
    SETTINGS("Settings"),
    TEST("Test"),
    VERSION("Version"),
    WORLD("World"),
    LOCATION("Location"),
    ;

    final String section;

    MessagesHelp(String section) {
        this.section = section;
    }

    @Override
    public String prefix() {
        return "Help.";
    }

    @Override
    public FileData file() {
        return Message_RTP.getLang();
    }

    @Override
    public String section() {
        return section;
    }
}
