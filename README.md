# Better-RTP

Server-side random teleport for NeoForge 1.21.1, with a chest menu for picking a random spot, a biome or a structure. Players don't need to install anything.

## Features

- `/rtp` opens a menu with paged biome and structure lists, a mod filter and a name search.
- Destinations come from the current dimension, including ones added by mods and datapacks.
- Separate prices and cooldowns for random, biome and structure teleports, plus structure tiers.
- Blacklist destinations by ID, tag or wildcard.
- Warmup, with cancellation on movement or damage until the teleport happens.
- Optional support for SimpleEconomy, Better-Leveling and FTB Chunks.

## Requirements and installation

- Minecraft 1.21.1
- NeoForge 21.1.234 or newer in the 21.1 line
- Java 21

Put the Better-RTP jar in the **server's** `mods` folder and start the server. It is not needed on clients. The config is created at `config/betterrtp.json`.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/rtp` | Open the menu | Everyone |
| `/rtp random` | Teleport to a random spot | Everyone |
| `/rtp biome <id>` | Teleport into a biome, for example `minecraft:cherry_grove` | Everyone |
| `/rtp structure <id>` | Teleport near a structure, for example `minecraft:mansion` | Everyone |
| `/betterrtp ...` | Same as `/rtp` | Everyone |
| `/betterrtp reload` | Reload the config | Permission level 2 |

Players with permission level 2 or higher are operators here: they skip the warmup and cooldown, but still pay prices.

**Cancellation:** for non-operators, moving or taking damage cancels the teleport at any point before it happens, including during the search. Death, changing dimension and logging out cancel it for everyone.

**If another mod already has `/rtp`:** Better-RTP leaves it alone and `/betterrtp` still works. Set `overrideRtp` to `true` and restart the server to replace it. A mod that registers `/rtp` after Better-RTP does may not be handled.

**Reloading:** `/betterrtp reload` applies to new teleports; ones already in progress keep their old settings. If the file is invalid, the previous settings stay active and the error is shown. A changed `overrideRtp` needs a restart. An invalid file at server startup stops the mod from loading.

## Optional dependencies

None of these are required. Better-RTP checks whether each mod is installed, then uses its API.

| Mod | With it | Without it |
| --- | --- | --- |
| **SimpleEconomy** | Prices are charged in whole coins | **Every teleport is free** |
| **Better-Leveling** | Player levels shorten cooldowns | Full cooldowns |
| **FTB Chunks** | Landing in any claimed chunk is refused, including your own claims | No claim checks |

Before a paid search starts, Better-RTP checks the player's balance. Money is taken only after a landing spot has been found, and Better-RTP requests a refund if the teleport then fails or is cancelled. Failed refunds are written to the server log.

An installed mod with a missing or incompatible API does **not** count as absent:

- **SimpleEconomy:** every teleport with a price above zero is refused, including when your version lacks the `com.simpleeconomy.api` API. Free teleports still work.
- **FTB Chunks:** every landing is refused, so no teleport succeeds. The same happens when its claims cannot be read.
- **Better-Leveling:** players count as level 0 and get the full cooldown.

## Configuration

| Setting | Default | Meaning |
| --- | --- | --- |
| `minRadius` | `500` | Closest distance in blocks from where the player stands |
| `maxRadius` | `5000` | Farthest distance in blocks |
| `samples` | `32` | Candidate positions tried per search, 1–1024 |
| `warmupSeconds` | `3` | Delay before the search starts, 0–3600 |
| `overrideRtp` | `false` | Replace another mod's `/rtp` |
| `reductionPerLevel` | `0.005` | Cooldown fraction removed per level (0.5%) |
| `maxReduction` | `0.5` | Largest total reduction (50%) |
| `random` | `0` coins, `30` s | Price and cooldown for random teleports |
| `biome` | `25` coins, `60` s | Price and cooldown for biomes |
| `structure` | `150` coins, `120` s | Price and cooldown for structures that match no tier |
| `blacklist` | `[]` | Destinations that are never offered |
| `tiers` | see below | Special structure prices and cooldowns |

Default tiers:

| Tier | Matches | Price | Cooldown |
| --- | --- | --- | --- |
| `end_city` | `minecraft:end_city` | 2500 | 900 s |
| `ancient_city` | `minecraft:ancient_city` | 2500 | 900 s |
| `stronghold` | `minecraft:stronghold` | 2000 | 600 s |
| `bastion` | `minecraft:bastion_remnant` | 1500 | 600 s |
| `trial_chambers` | `minecraft:trial_chambers` | 1000 | 300 s |
| `modded_boss` | `*:*boss*` | 2500 | 900 s |
| `modded_dungeon` | `*:*dungeon*` | 1000 | 300 s |

### Tiers, tags and the blacklist

```json
{
  "tiers": [
    { "name": "villages", "price": 300, "cooldownSeconds": 180, "match": ["#minecraft:village"] },
    { "name": "end_city", "price": 2500, "cooldownSeconds": 900, "match": ["minecraft:end_city"] }
  ],
  "blacklist": ["minecraft:stronghold", "#minecraft:is_ocean", "examplemod:*"]
}
```

- A pattern is `namespace:path` for an ID or `#namespace:path` for a tag. `*` is a wildcard.
- Tiers apply to structures only, and the first match wins. Tier names must be unique, and each tier needs all four fields.
- `tiers` and `blacklist` are exactly what you list. The example above **replaces** the default tiers. Leaving `tiers` out of the file means no tiers.
- Other omitted settings use their defaults. Unknown or duplicate keys are errors.
- Blacklist `betterrtp:random` to disable random teleport.

Level reduction is `level × reductionPerLevel`, capped at `maxReduction`, and the resulting cooldown is rounded up to a whole second. A player has one shared cooldown, set by the destination they last teleported to. It starts after a successful teleport and resets when the server restarts.

Unsuccessful searches and failed balance checks also give non-operators a short retry delay.

## Landing checks and search limits

Before teleporting, Better-RTP looks for a spot inside the world border with:

- room for the player's feet and head, with no fluid or collision;
- a solid floor, or still water for ocean destinations;
- none of these at the spot or directly beside it: lava, fire, campfires, cactus, magma, sweet berry bushes, wither roses, pointed dripstone, powder snow or portals.

In dimensions with a ceiling, such as the Nether, it stays below the roof and never stands you on bedrock.

These checks **do not make a teleport risk-free**. They ignore mobs, nearby drops, falling blocks and unlisted modded hazards, and the area can change after you arrive.

Searches are limited, so they can fail even when the target exists:

- Landing spots stay between `minRadius` and `maxRadius` and inside the world border. A small border may leave no valid area.
- Each search is limited in positions and time, so rare or small biomes and structures can be missed. Raising `samples` allows more positions, at the cost of more server work.
- Structures are located only if they use vanilla's random-spread or concentric-rings placement. A modded structure with its own placement type can appear in the list but never be found.
- Biome sampling uses world-generator noise without requesting chunks. Biomes tagged `c:is_underground` are sampled down through the terrain, others at surface height. A modded cave biome without that tag may not be found.
- Random teleports avoid ocean biomes.
- Checking structure placement can generate structure starts, and checking the final landing spot can generate terrain. Consider pre-generating your world.
- A spot that fails the checks is rejected; after a few attempts the request fails.
- In open-sky dimensions, random and structure teleports put you on the surface. For underground structures such as strongholds or ancient cities, you have to dig down yourself.
- Biome teleports can put you in a cave when the requested biome is there and no suitable surface spot matches. Only some underground columns are checked, so small cave areas can be missed.

## Manual multiplayer smoke checklist

Run this on a test copy of your server with your own mod list.

- [ ] A client without Better-RTP can join and open `/rtp`.
- [ ] Menu paging, mod filter and search work, and no menu item can be taken or moved.
- [ ] Random, biome and structure teleports work in the Overworld, Nether and End.
- [ ] A cave biome such as `minecraft:lush_caves` lands you in a cave inside that biome.
- [ ] A structure such as `minecraft:stronghold` lands you on the surface above it.
- [ ] For a non-operator, moving or taking damage during warmup or search cancels without charging.
- [ ] Death, changing dimension and logging out cancel a pending teleport, for operators too.
- [ ] Two players can teleport at the same time.
- [ ] Cooldowns apply to normal players; operators skip cooldown and warmup.
- [ ] `/betterrtp reload` accepts a valid change and rejects a broken file.
- [ ] Blacklisted destinations are hidden and refused by command.
- [ ] With SimpleEconomy: balances change once, and a player without enough money is refused before the search and briefly delayed.
- [ ] With Better-Leveling: a levelled player sees a shorter cooldown.
- [ ] With FTB Chunks: players do not land in claimed chunks.
- [ ] With another `/rtp` mod: check both `overrideRtp` values, restarting in between.

## Building

With JDK 21:

```bash
nice -n 19 ./gradlew clean test build --no-parallel --max-workers=1
```

The jar is written to `build/libs/`.

## License

MIT
