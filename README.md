<!-- github-only -->
<div align="center">

# Better-RTP

**A random teleport menu with biome and structure search for NeoForge servers.**

[![Minecraft version](https://img.shields.io/badge/minecraft-1.21.1-62B47A)](https://github.com/sennecools/Better-RTP)
[![Loader](https://img.shields.io/badge/loader-NeoForge-F16436)](https://github.com/sennecools/Better-RTP)
![Side](https://img.shields.io/badge/side-server--side-4FACFE)
[![License](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)
[![Build](https://github.com/sennecools/Better-RTP/actions/workflows/build.yml/badge.svg)](https://github.com/sennecools/Better-RTP/actions/workflows/build.yml)

</div>

<!-- /github-only -->
Better-RTP adds an `/rtp` chest menu to your server. Players can jump to a random spot, or pick a biome or structure and
get sent there. Biomes and structures from mods and datapacks show up automatically.

**Minecraft 1.21.1** · **NeoForge 21.1.234 or newer** · **Java 21** · Server-side, no client install needed

## Features

- **Chest menu** with biome and structure lists, a mod filter and name search.
- **Modded worlds:** biomes and structures added by mods and datapacks are listed, and shown with an item from their own mod.
- **Prices and cooldowns** set separately for random, biome and structure teleports.
- **Structure tiers:** make end cities, strongholds or boss structures cost more.
- **Blacklist** destinations by ID, tag or wildcard.
- **Warmup** that cancels when a player moves or takes damage.
- **Search progress** in the action bar, with a clickable cancel link or `/rtp cancel`.
- **Safer landings:** avoids lava, fire and other common hazards.

## Screenshots

| Hub | Structure search |
|:-:|:-:|
| ![The /rtp hub menu](docs/screenshots/rtp-hub.png) | ![Structure search entry with its tooltip](docs/screenshots/rtp-structures.png) |

![Biome list with a price and a level-based cooldown tooltip](docs/screenshots/rtp-biomes.png)

## Commands

| Command | What it does |
|---|---|
| `/rtp` | Open the menu |
| `/rtp cancel` | Cancel your teleport in progress |
| `/rtp random` | Teleport to a random spot |
| `/rtp biome <id>` | Go to a biome, e.g. `minecraft:cherry_grove` |
| `/rtp structure <id>` | Go near a structure, e.g. `minecraft:mansion` |
| `/betterrtp ...` | Same as `/rtp` |
| `/betterrtp reload` | **Admin:** reload the config |

Everyone can teleport. Operators (level 2) skip the warmup and cooldown but still pay.

If another mod already owns `/rtp`, use `/betterrtp`, or set `overrideRtp` to `true` and restart.

## Installation

1. Put the JAR in the server's `mods/` folder.
2. Start the server once to create `config/betterrtp.json`.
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

Menu icons come from the destination's mod: an item named like it, otherwise the mod's creative tab icon. Vanilla and
datapack-only destinations use vanilla items. To pick one yourself:

```json
"iconOverrides": { "cataclysm:soul_black_smith": "cataclysm:monstrous_horn" }
```

Very rare destinations are not always found. Raise `samples` to search harder. Landing checks do not cover mobs or every
modded hazard, and pre-generating your world helps performance.

## Optional Integrations

- **[SimpleEconomy](https://modrinth.com/mod/simple-economies):** charges coins for teleports. Without it, every teleport is free.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** higher levels get shorter cooldowns.
- **FTB Chunks:** players never land in claimed chunks.

Money is only taken once a landing spot is found, and it is refunded if the teleport fails. If SimpleEconomy or FTB
Chunks is installed but incompatible, Better-RTP refuses the affected teleports instead of ignoring the mod.

## Support

Bug reports and ideas go to the [issue tracker](https://github.com/sennecools/Better-RTP/issues). Please include your
Minecraft version and `latest.log`.

## Related Mods

Part of a small set of server-side mods that work alone and pick each other up when installed together:
[SimpleEconomy](https://modrinth.com/mod/simple-economies) for money and shops,
[Better Leveling](https://github.com/sennecools/Better-Leveling) for levels and daily challenges,
[Better Discord Link](https://github.com/sennecools/Better-Discord-Link) for the Discord bridge and
[Better TabList](https://modrinth.com/mod/better-tablist) for the tab list.

<!-- modrinth-end -->

## Building

With Java 21, run `./gradlew build`. The JAR ends up in `build/libs/`.

## License

[MIT](LICENSE)
