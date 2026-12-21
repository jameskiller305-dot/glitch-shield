# Glitch Mace (Paper 26.3)

Contents
- GlitchMace-ResourcePack.zip : animated glitching textures + models (mace x2 modes, 8 fragments, 9 pedestals, blue screen)
- plugin/ : plugin source (Gradle). tools/make_pack.py regenerates the pack.

## Build
1. Install JDK 25 and Gradle (or use a Gradle wrapper).
2. Set the real Paper API version for your server in plugin/gradle.properties (paperApi=...).
3. cd plugin && gradle jar  ->  build/libs/GlitchMace-1.0.0.jar  -> put in /plugins

## Resource pack
Host GlitchMace-ResourcePack.zip (any direct-download URL) and either
- set resource-pack in server.properties, or
- fill resource-pack.url / sha1 in plugins/GlitchMace/config.yml
Current zip SHA-1: c512b7dc150dcdc85f3dcd3e097ba2a42b0d1e4c
If the client says the pack is for a different version, bump min_format/max_format in pack.mcmeta (tools/make_pack.py).

## First setup
1. Stand looking at the Rift Forge block: /glitchmace forge set
2. Test: /glitchmace event start   (45s sky glitch -> screen breaks -> /bluescreen enter)
3. When the event ends the Rift Forge block is replaced by the Glitch Altar (/glitchmace forge place to force it).

## Controls
F = switch mode | Right-click = ability 1 | Shift+Right-click = ability 2 | Q = Blue Screen ultimate (charge by hitting)
Glitch Altar recipe: 4 Glitched Fragments, 2 Maces, 1 Dragon Egg, 1 Spire Trim, 1 Silence Trim.
Admin: /glitchmace give mace|fragment <1-8>, /glitchmace event start|stop, /glitchmace forge set|place|remove|unlock

## Updated fragment powers
Each Glitched Fragment now has an active right-click ability with an individual cooldown:
Nullification (35s), Overflow (42s), Segfault (48s), Memory Overload (55s), Data Drain (38s), Kernel Panic (55s), Deadlock (45s), and System Failure (70s). The fragment name/lore identifies its power.

The Glitch Mace has been buffed in `plugin/src/main/resources/config.yml`: both mode abilities have larger radii and higher damage, passives are stronger, and the Blue Screen ultimate has a larger radius, more damage, faster charge generation, and a shorter cooldown.

The ultimate cutscene mannequin now visibly equips the Glitch Mace and the displayed mace alternates modes on a timed beat, finishing in Corrupted mode. Note: Paper's public Bukkit API does not expose a supported way to hide the player's complete HUD/hotbar or attach a true full-screen camera overlay. The existing Blue Screen screen models are world-space displays, not a client HUD replacement; a true first-person BSOD overlay and camera-directed cutscene require a client-side mod or a custom client implementation. This update does not pretend those limitations are solved by moving an entity display closer to the player.


## Glitch Shield (v1.1.0)
- `/glitchmace give shield [player]` gives the custom Glitch Shield.
- Custom Java resource-pack texture and 3D shield model: `glitchmace:item/glitch_shield`.
- **F** activates Error Reflection for a short guard window; projectiles are sent back and melee attackers are pushed away.
- **Sneak + Right-click** activates System Crash, a damaging knockback pulse.
- **Passive — Corrupted Barrier:** blocking has a chance to prevent shield durability loss.
- **Passive — Data Corruption:** every third blocked hit releases a small corruption pulse.
- **Q** activates Firewall when fully charged by blocking. It greatly reduces incoming damage for 8 seconds, stores part of the damage absorbed, then releases a final shockwave.
- Shield values are configurable under `shield:` in `config.yml`.

The updated plugin source and Java resource pack are supplied separately in this release. The plugin JAR has not been compiled in this environment: the project requires JDK 25 and Gradle, neither of which is installed here.
