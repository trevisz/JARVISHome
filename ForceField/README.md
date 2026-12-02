# JARVIS Home

A configurable protection and Iron Legion companion mod for **Minecraft 1.7.10**, **Forge 10.13.4.1614**, and **Java 8**.

## Download and requirements

Download `forcefield-1.0.0.jar` from [GitHub Releases](https://github.com/trevisz/JARVISHome/releases). Install the same JAR on the Forge server and every client. Fisk's Superheroes and the SIND heropack are required on both sides only for Iron Legion armor features; the basic projectors work without them.

## Projector blocks

Both projectors appear in the **JARVIS Home** creative tab:

- **J.A.R.V.I.S. Projector**: all field features and full unauthorized-access response.
- **J.A.R.V.I.S. Lite Projector**: field features without access-denied audio and Iron Legion response.

The placer owns the projector, identified by UUID persisted with world data. Only the owner can open and edit the settings. Other players receive the unauthorized screen. Multiple active projectors, including Lite, are supported.

## Configure a field

Right-click your projector and use the in-game panel:

1. Toggle the field on/off.
2. Select sphere/dome, cube or cylinder.
3. Choose radius 1–128 blocks.
4. Toggle hostile mobs, passive/neutral mobs, players and dangerous-entity filters.
5. Set damage, including the 100,000,000 lethal setting.
6. Choose subtle translucent, invisible, glass or custom registered block appearance.
7. Edit the allowlist.

Use semicolon-separated allowlist values. Supported prefixes:

```text
player:PlayerName
uuid:00000000-0000-0000-0000-000000000000
entity:modid:registry_id
class:package.EntityClass
```

Unprefixed player names, UUIDs, entity IDs and full class names are also accepted.

The mod preserves existing world blocks. Physical barrier blocks occupy air; the mathematical surface still blocks entities if it passes through existing blocks. Authorized entities do not collide with the barrier. Unauthorized mining and explosions are blocked at the surface. The dangerous-entity filter covers primed TNT, TNT minecarts, arrows, fireballs, thrown potions and Ender Pearls; dropped items and XP orbs are ignored. Owner and allowlisted entities are immune to field damage.

The server sends private J.A.R.V.I.S. logs to the projector owner for intrusion attempts, eliminations, authorized player entry/exit, access denials and relevant boundary changes.

## Bracelet and hangar

1. Obtain the **Iron Legion Command Bracelet** from the JARVIS Home creative tab.
2. Hold it and right-click the top of a solid floor. The server checks the full row first, then places ten Fisk Holographic Display Stands with one free block between each.
3. The display stands are left empty and have no player assigned; this prevents duplicate skin holograms. Armor is equipped only on the spawned NPCs.
4. Keep the bracelet anywhere in your inventory and press **G** to call the legion. Press again to recall it. Rebind the key in **Options → Controls → JARVIS Home**.

The hangar is associated with the placing player's UUID and stored as world data. A different player cannot control it. At most two legions can operate on one server; a 12-second cooldown limits repeated call/recall cycles.

The ten selected SIND suits are Iron Legion Drone, Marks 7, 32, 39, 42, 46 and 47, plus War Machine Marks 2, 3 and 4. The mod uses these registry IDs:

```text
sind:ironlegiondrone, sind:mark7, sind:mark32, sind:mark39, sind:mark42,
sind:mark46, sind:mark47, sind:warmachine_mk2, sind:warmachine_mk3, sind:warmachine_mk4
```

On the ground, units use land navigation to follow and circle the owner. When the owner is airborne, units fly to keep up. They attack nearby hostile mobs and mobs hit by the owner. Target searches are throttled to every 10 ticks. A lost unit is recreated while a mission remains active. Logout/restart recovery removes orphaned tagged NPCs and does not force-load chunks.

### Audio and multiplayer

The four included clips play in call/arrival/recall/return order. The server broadcasts each audio event once to clients within range. Clients queue the MP3s locally and soften volume with distance. Dedicated servers use the common proxy and do not load client GUI/audio classes.

### Build

From this directory, with Java 8:

```powershell
.\gradlew.bat reobf
```

Install/distribute `build/libs/forcefield-1.0.0.jar`, not the unmapped output of the plain `jar` task. See root [`CHATGPT.md`](../CHATGPT.md) for project architecture and maintenance instructions.
