<!-- github-only -->
<div align="center">

# Better-RTP

**A random teleport menu with biome and structure search for NeoForge servers.**

[![CI](https://github.com/sennecools/Better-RTP/actions/workflows/ci.yml/badge.svg)](https://github.com/sennecools/Better-RTP/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/sennecools/Better-RTP?label=version&color=blue)](https://github.com/sennecools/Better-RTP/releases)

[![Minecraft 1.21.1](https://img.shields.io/badge/minecraft-1.21.1-62B47A)](#quick-start)
[![Loader: NeoForge](https://img.shields.io/badge/loader-NeoForge-F16436)](#quick-start)
[![Side: server](https://img.shields.io/badge/side-server--side-4FACFE)](#quick-start)
[![License: MIT](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

</div>

<!-- /github-only -->
Better-RTP adds an `/rtp` chest menu to your server. Players can jump to a random spot, or pick a biome or structure and
get sent there. Biomes and structures from mods and datapacks show up automatically.

| | |
|---|---|
| **Minecraft** | 1.21.1 |
| **Mod loader** | NeoForge 21.1.234 or a newer 21.1.x |
| **Java** | 21 |
| **Server** | Required |
| **Players** | Nothing to install |
| **Other mods** | None required, see [Optional Integrations](#optional-integrations) |

## Features

- **Chest menu** with biome and structure lists, a mod filter and name search.
- **Modded worlds:** biomes and structures added by mods and datapacks are listed, and shown with an item from their own mod.
- **Prices and cooldowns** set separately for random, biome and structure teleports.
- **Structure tiers:** make end cities, strongholds or boss structures cost more.
- **Blacklist** destinations by ID, tag or wildcard.
- **Warmup** that cancels when a player moves or takes damage.
- **Search progress** in the action bar. Cancel with the link in chat or `/rtp cancel`.
- **Safer landings:** avoids lava, fire and other common hazards.

## Screenshots

| Hub | Structures button |
|:-:|:-:|
| ![The /rtp hub menu](docs/screenshots/rtp-hub.png) | ![The hub with the Structures button hovered, showing its tooltip](docs/screenshots/rtp-structures.png) |

![Biome list with a price and a level-based cooldown tooltip](docs/screenshots/rtp-biomes.png)

The biome list comes from a modded server with its own prices, so yours will look different.

## Quick Start

You need a working NeoForge 1.21.1 server. If you don't have one yet, start with the
[NeoForge server guide](https://docs.neoforged.net/user/docs/server/).

1. **Add the mod.** Stop the server and put `betterrtp-neoforge-1.21.1-<version>.jar` from the
   [releases page](https://github.com/sennecools/Better-RTP/releases) or
   [Modrinth](https://modrinth.com/mod/better-rtp-server) in the server's `mods/` folder.
2. **Start the server.** This creates `config/betterrtp.json` with the default settings.
3. **Join and run `/rtp`.** To change a setting, edit the config file and run `/betterrtp reload`.

## Commands and Permissions

| Command | What it does | Who can use it |
|---|---|---|
| `/rtp` | Open the menu | Everyone |
| `/rtp random` | Teleport to a random spot | Everyone |
| `/rtp biome <id>` | Go to a biome, e.g. `minecraft:cherry_grove` | Everyone |
| `/rtp structure <id>` | Go near a structure, e.g. `minecraft:mansion` | Everyone |
| `/rtp cancel` | Cancel your teleport in progress | Everyone |
| `/betterrtp ...` | Same as `/rtp`, with all the options above | Everyone |
| `/betterrtp reload` | Reload the config | Operators (level 2 or higher) and the console |

You can only pick biomes and structures that exist in the dimension you are in.

Operators (level 2 or higher) skip the warmup and cooldown, and moving or taking damage does not cancel their teleport.
They still pay. There are no permission nodes for permission mods such as LuckPerms.

If another mod already owns `/rtp`, use `/betterrtp`, or set `overrideRtp` to `true` and restart.

## Configuration

The settings are in `config/betterrtp.json`. This is the complete default config, so you can copy it to start over:

```json
{
  "minRadius": 500,
  "maxRadius": 5000,
  "samples": 32,
  "warmupSeconds": 3,
  "overrideRtp": false,
  "reductionPerLevel": 0.005,
  "maxReduction": 0.5,
  "random": { "price": 0, "cooldownSeconds": 30 },
  "biome": { "price": 25, "cooldownSeconds": 60 },
  "structure": { "price": 150, "cooldownSeconds": 120 },
  "blacklist": [],
  "tiers": [
    { "name": "end_city", "price": 2500, "cooldownSeconds": 900, "match": ["minecraft:end_city"] },
    { "name": "ancient_city", "price": 2500, "cooldownSeconds": 900, "match": ["minecraft:ancient_city"] },
    { "name": "stronghold", "price": 2000, "cooldownSeconds": 600, "match": ["minecraft:stronghold"] },
    { "name": "bastion", "price": 1500, "cooldownSeconds": 600, "match": ["minecraft:bastion_remnant"] },
    { "name": "trial_chambers", "price": 1000, "cooldownSeconds": 300, "match": ["minecraft:trial_chambers"] },
    { "name": "modded_boss", "price": 2500, "cooldownSeconds": 900, "match": ["*:*boss*"] },
    { "name": "modded_dungeon", "price": 1000, "cooldownSeconds": 300, "match": ["*:*dungeon*"] }
  ],
  "iconOverrides": {}
}
```

| Setting | What it does |
|---|---|
| `minRadius` | Closest distance in blocks from where the player stands. |
| `maxRadius` | Farthest distance in blocks. Must be larger than `minRadius`. |
| `samples` | Spots tried per random or biome search, 1 to 1024. Higher finds rare biomes more often but takes more work. |
| `warmupSeconds` | How long a player must stand still first, 0 to 3600. |
| `overrideRtp` | `true` takes over `/rtp` when another mod already uses it. Needs a restart. |
| `reductionPerLevel` | Part of the cooldown removed per Better Leveling level, 0 to 1. `0.005` is 0.5%. |
| `maxReduction` | Most that levels can remove from a cooldown, 0 to 1. `0.5` is half. |
| `random` | Price and cooldown of a random teleport. |
| `biome` | Price and cooldown of a biome teleport. |
| `structure` | Price and cooldown of a structure that matches no tier. |
| `blacklist` | Destinations nobody can use. Takes the patterns below. |
| `tiers` | Special prices for certain structures. The first tier that matches is used. |
| `iconOverrides` | Your own menu icons, see [Menu icons](#menu-icons). |

These keys are used inside `random`, `biome`, `structure` and `tiers`:

| Key | What it does |
|---|---|
| `price` | Price in whole coins. Only charged when SimpleEconomy is installed. |
| `cooldownSeconds` | Wait after a successful teleport. It blocks every type of teleport, not only the one just used. |
| `name` | Tiers only: a unique name for you to recognise the tier. |
| `match` | Tiers only: the structures in this tier, as one or more of the patterns below. |

### Examples

Change these keys in your existing file and keep the rest as it is.

Search farther away and try more spots, which helps with rare biomes:

```json
"minRadius": 2000,
"maxRadius": 20000,
"samples": 128,
```

Turn off the random teleport, mansions and every village:

```json
"blacklist": ["betterrtp:random", "minecraft:mansion", "#minecraft:village"],
```

Give one structure its own price and cooldown by adding this line at the top of the `tiers` list:

```json
{ "name": "mansion", "price": 3000, "cooldownSeconds": 1200, "match": ["minecraft:mansion"] },
```

### Patterns

`blacklist` and `match` accept these patterns, where `*` stands for any text:

| Pattern | Matches |
|---|---|
| `"minecraft:mansion"` | One biome or structure |
| `"#minecraft:village"` | Everything with that tag |
| `"minecraft:ruined_portal*"` | Every ID that starts with this |
| `"betterrtp:random"` | The random teleport itself, to turn it off with `blacklist` |

### Menu icons

Menu icons come from the destination's mod: an item named like it, otherwise the mod's creative tab icon. Vanilla and
datapack-only destinations use vanilla items. To pick one yourself, replace `{}` after `iconOverrides` with a biome or
structure ID and an item ID:

```json
{ "minecraft:mansion": "minecraft:totem_of_undying" }
```

### Good to know

- The file is strict JSON: no comments, no comma after the last item, and unknown settings are an error.
- After a mistake, `/betterrtp reload` shows the error and keeps the old settings. The server will not start with a broken
  config, so test your changes with a reload first.
- A setting you leave out uses its default, except `tiers` and `blacklist`: without those there are no tiers and nothing is
  blocked.
- The generated file also has a `_help` block that explains each setting. The mod ignores it and you can delete it.
- Rare destinations are not always found. Raise `samples` for biomes, or `maxRadius` to search a larger area.
- After a failed or cancelled search, players wait 10 seconds before they can try again.
- Cooldowns are not saved, so a server restart clears them.
- Landing checks do not cover mobs or every modded hazard, and pre-generating your world helps performance.

## Optional Integrations

Better-RTP detects these mods on its own. There is nothing to set up.

- **[SimpleEconomy](https://modrinth.com/mod/simple-economies):** charges coins for teleports. Needs version 2.0.0 or newer. Without it, every
  teleport is free.
- **[Better Leveling](https://github.com/sennecools/Better-Leveling):** higher levels get shorter cooldowns.
- **FTB Chunks:** players never land in claimed chunks, including their own.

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

You need Git and JDK 21.

```sh
git clone https://github.com/sennecools/Better-RTP.git
cd Better-RTP
./gradlew build
```

This also runs the unit tests. The mod is `build/libs/betterrtp-neoforge-1.21.1-<version>.jar`, not the one ending in
`-sources.jar`. On Windows, use `gradlew.bat` instead of `./gradlew`.

| Task | What it does |
|---|---|
| `./gradlew test` | Run only the unit tests |
| `./gradlew runServer` | Start a development server with the mod loaded |

## License

[MIT](LICENSE)
