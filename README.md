<div align="center">

# Better-RTP

**A server-side random teleport menu for NeoForge.**

![Minecraft version](https://img.shields.io/badge/minecraft-1.21.1-62B47A)
![Loader](https://img.shields.io/badge/loader-NeoForge-F16436)
![Server-side](https://img.shields.io/badge/side-server--side-4FACFE)
[![License](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

</div>

An `/rtp` menu for your Minecraft server. Players can teleport to a random spot, or pick a biome or structure to travel to.

**Minecraft 1.21.1** · **NeoForge** · **Java 21** · Server-only (no client install needed)

## Features

- **Chest menu** with biome and structure lists, mod filter and name search.
- **Works with modded worlds:** biomes and structures added by mods and datapacks show up too.
- **Modded menu icons:** a modded biome or structure is shown with an item from its own mod.
- **Prices and cooldowns** set separately for random, biome and structure teleports.
- **Structure tiers:** make end cities, strongholds or boss structures cost more.
- **Blacklist** destinations by ID, tag or wildcard.
- **Warmup** that cancels when a player moves or takes damage.
- **Safer landings:** avoids lava, fire and other common hazards.

## Commands

| Command | What it does |
|---|---|
| `/rtp` | Open the menu |
| `/rtp random` | Teleport to a random spot |
| `/rtp biome <id>` | Go to a biome, e.g. `minecraft:cherry_grove` |
| `/rtp structure <id>` | Go near a structure, e.g. `minecraft:mansion` |
| `/betterrtp ...` | Same as `/rtp` |
| `/betterrtp reload` | **Admin:** reload the config |

Everyone can teleport. Operators (level 2) skip the warmup and cooldown but still pay.

## Optional Integrations

- **[SimpleEconomy](https://github.com/sennecools/SimpleEconomy):** charges coins for teleports. Without it, every teleport is free.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** higher levels get shorter cooldowns.
- **FTB Chunks:** players never land in claimed chunks.

Money is only taken once a landing spot is found, and refunded if the teleport fails. If SimpleEconomy or FTB Chunks
is installed but incompatible, Better-RTP refuses the affected teleports instead of ignoring the mod.

## Installation & Configuration

1. Put the JAR in the server's `mods/` folder (NeoForge 21.1.234 or newer in the 21.1 line).
2. Start the server to create `config/betterrtp.json`.
3. Edit it, then run `/betterrtp reload`.

| Setting | Default |
|---|---|
| `minRadius` / `maxRadius` | 500 / 5000 blocks from the player |
| `warmupSeconds` | 3 |
| `random` | free, 30 s cooldown |
| `biome` | 25 coins, 60 s cooldown |
| `structure` | 150 coins, 120 s cooldown |
| `tiers` | rarer structures cost 1000 to 2500 coins |
| `blacklist` | empty |
| `iconOverrides` | empty |

Menu icons come from the destination's mod: an item named like it, else the mod's creative tab icon. Vanilla and
datapack-only destinations use vanilla items. To choose one yourself:

```json
"iconOverrides": { "cataclysm:soul_black_smith": "cataclysm:monstrous_horn" }
```

If another mod already has `/rtp`, use `/betterrtp`, or set `overrideRtp` to `true` and restart.

Good to know: very rare destinations are not always found (raise `samples` to search harder), and landing checks do not
cover mobs or every modded hazard. Pre-generating your world helps performance.

## Building

With Java 21, run `./gradlew build`. The JAR ends up in `build/libs/`.

## License

[MIT](LICENSE)
