# JARVIS Home

A configurable protection and Iron Legion companion mod for **Minecraft 1.7.10**, **Forge 10.13.4.1614**, and **Java 8**.

## Download and requirements

Download the current JAR from [GitHub Releases](https://github.com/trevisz/JARVISHome/releases). Install the same JAR on the Forge server and every client. Fisk's Superheroes and the SIND heropack are required on both sides only for Iron Legion armor features; the basic projectors work without them.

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
2. Hold it and right-click the top of a solid floor. The server checks the full row first, then places ten Fisk Holographic Display Stands with one free block between each and equips them with the selected SIND suits.
3. The stands remain in the world. Their armor inventory is cleared only for deployed or piloted suits, preventing duplicates while keeping every stand position visible.
4. Keep the bracelet anywhere in your inventory. Press **G** to call or recall the available Legion suits. Press **H** to call one random available suit without audio; press **H** again after exiting it to recall that same suit. Both keys can be rebound in **Options → Controls → JARVIS Home**.

The hangar is associated with the placing player's UUID and stored as world data. Only its owner can enter the suits or interact with its display stands; the stands' inventory GUI is sealed. If a Legion is already active, **H** detaches one unit and **G** continues to call the others. Sentry Mode returning an armor entity transfers control back to J.A.R.V.I.S. To move the hangar, first return every suit and exit any suit, then hold the bracelet and right-click a registered stand. The mod clears all stand inventories before deleting the stands, so no armor drops. Removal is refused while units are deployed or piloted. A two-unit server cap and a 12-second cooldown prevent duplicate launches.

On the ground, the units switch off flight and follow through Minecraft's normal path navigation. When their owner flies, they enable Fisk flight and move with block collision, at varied positions several blocks around the owner. A solo suit flies to a point in front of the owner, lands, and faces the same way so its back faces the owner for entry. Friendly fire between units in one hangar is canceled. The owner can enter any unit; when Sentry Mode returns it to the world, J.A.R.V.I.S. takes control again. Pilot death/disconnect or removal of tagged armor pieces clears those pieces without drops and restores that roster slot.

The ten selected SIND suits are Iron Legion Drone, Marks 7, 32, 39, 42, 46 and 47, plus War Machine Marks 2, 3 and 4. The mod uses these registry IDs:

```text
sind:ironlegiondrone, sind:mark7, sind:mark32, sind:mark39, sind:mark42,
sind:mark46, sind:mark47, sind:warmachine_mk2, sind:warmachine_mk3, sind:warmachine_mk4
```

On the ground, units use land navigation to follow and circle the owner. When the owner is airborne, units fly to keep up. They attack nearby hostile mobs and the mob the owner attacks. Once a target is selected, the Legion pursues it until it dies, despawns or changes dimension. If its chunk unloads, pursuit pauses and resumes when the chunk loads; the mod never force-loads chunks. Target searches are throttled to every 10 ticks. A lost Legion unit is recreated while a mission remains active. Logout/restart recovery removes orphaned tagged NPCs, clears worn tagged armor safely, and restores stands without forcing chunks.

### Audio and multiplayer

The four included clips play in Legion call/arrival/recall/return order. Solo calls have no audio. The server broadcasts each audio event once to clients within range. Clients queue the MP3s locally and soften volume with distance. Dedicated servers use the common proxy and do not load client GUI/audio classes.

### Build

From this directory, with Java 8:

```powershell
.\gradlew.bat reobf
```

Install/distribute `build/libs/forcefield-1.2.0.jar`, not the unmapped output of the plain `jar` task. See root [`CHATGPT.md`](../CHATGPT.md) for project architecture and maintenance instructions.
