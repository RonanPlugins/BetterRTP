# Temporary configuration migrations

BetterRTP stores the current configuration format on load, including reloads, so the rest of the plugin can use only the current keys. Older configurations are supported for a transition period by one dedicated class: [ConfigMigrations.java](../BetterRTP-Core/src/main/java/me/SuperRonanCraft/BetterRTP/references/file/ConfigMigrations.java).

## Current migrations

| Legacy configuration | Replacement |
| --- | --- |
| `DisabledWorlds` | `WorldFilter.Worlds`, with `WorldFilter.Whitelist: false` for released configurations. |
| `Settings.Cooldown.LockAfter` | Independent `Settings.Limit`, with a lifetime window (`Time: 0`) for a positive legacy limit. |
| `Sounds.ProtocolLibSound` in effects.yml | Removed; sound playback no longer needs ProtocolLib. |

The unreleased preview's `DisabledWorldsIsWhitelist` value is also preserved when migrating its list. If the current `WorldFilter` or `Settings.Limit` section is already explicitly configured, it takes precedence over the respective old settings. Old keys are removed when the converted file is saved. Empty lists are preserved. Repeated reloads do not overwrite the new values.

For example, an old config:

```yaml
DisabledWorlds:
  - prison
  - creative
```

is saved as:

```yaml
WorldFilter:
  Whitelist: false
  Worlds:
    - prison
    - creative
```

Read the release notes when upgrading across versions. Once a migration is retired, administrators skipping the transition release must update their configuration manually. Back up configurations before any upgrade.

## Development

Each temporary migration is a small method in `ConfigMigrations`, dispatched by file type from the existing load hook. Inspect stored keys with default copying disabled, migrate only when applicable, delete superseded keys and restore the default-copying option. The migrations are not part of runtime RTP, cooldown, sound, or settings logic.

To retire a migration, remove its invocation and method; when all are retired, remove the class and the one-line override in `FileOther`. The normal loader and current-key readers do not need changes. Keep database/data migrations separate: these config upgrades do not remove or rewrite existing stored RTP statistics.
