# Changelog

## Unreleased

- Balance and readiness are checked before the menu closes or warmup starts.
- Errors before a search starts no longer apply the 10 second failure cooldown.
- Search phase and progress show in the action bar, with a clickable cancel link and `/rtp cancel`.
- Modded biomes and structures show an item from their own mod in the menu.
- New `iconOverrides` setting to choose the icon of a biome or structure.

## 1.0.0

First release, for NeoForge 1.21.1. Server-side only.

- `/rtp` and `/betterrtp` menu and commands for random, biome and structure teleports.
- Mod filter and name search for destinations.
- JSON config with `/betterrtp reload`, structure tiers and an ID, tag and wildcard blacklist.
- Per-type prices and cooldowns, and a teleport warmup.
- Movement or damage cancels for non-operators until the teleport happens; death, dimension change and logout cancel for everyone.
- Balance check before paid searches, and a short retry delay for non-operators after unsuccessful searches or failed balance checks.
- Optional `/rtp` override when another mod owns the command.
- Optional SimpleEconomy prices, Better-Leveling cooldown reduction and FTB Chunks claim protection.
- Landing checks for common hazards, cave landings for underground biomes, and bounded destination searches.
