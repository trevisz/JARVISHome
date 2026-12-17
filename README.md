# JARVIS Home + Automatic World Backup

Two independent server-friendly mods for **Minecraft 1.7.10**, **Minecraft Forge 10.13.4.1614**, and **Java 8**. They share one source repository, but neither mod depends on the other.

## Downloads

Published, ready-to-install remapped JARs are on the [GitHub Releases page](https://github.com/trevisz/JARVISHome/releases). The 1.2.0 JAR listed below is the local candidate for in-game validation and has not been published yet:

| Mod | Release asset | What it does |
|---|---|---|
| **JARVIS Home** (`forcefield`) | `forcefield-1.2.0.jar` (candidate; MP validation pending) | Configurable protection projectors, private J.A.R.V.I.S. event messages, unauthorized-access response and optional SIND armor legion. |
| **Automatic World Backup** (`worldbackup`) | `worldbackup-1.0.0.jar` | Scheduled server-world snapshots, RAR/ZIP compression, status menu and backup rotation. |

Use the release downloads rather than Gradle's plain `jar` output. The release JARs are built with ForgeGradle's `reobf` task for runtime use.

## Install

### Singleplayer

1. Start Minecraft once with Forge 1.7.10, then close it.
2. Put the JAR for each mod you want in that Forge instance's `mods` folder.
3. Start the game. Each mod can also run without the other.

### Multiplayer

Install the **same JAR and version on the dedicated server and every connecting client**. The server owns the game state and checks permissions; clients provide screens, key bindings, textures and local audio playback.

For the Iron Legion visuals and powers, install compatible versions of **Fisk's Superheroes and the SIND heropack on both server and clients**. Those dependencies are optional for the rest of JARVIS Home. The backup destination and WinRAR detection belong to the server's computer, not a remote client's computer.

## JARVIS Home

JARVIS Home adds two projector blocks to the **JARVIS Home** creative tab:

- **J.A.R.V.I.S. Projector**: configurable force field, owner-only panel, J.A.R.V.I.S. chat notices and the full unauthorized-access response.
- **J.A.R.V.I.S. Lite Projector**: same configurable protection field without the access-denied audio or Iron Legion response.

The player who places a projector owns it. The server stores that UUID and only accepts configuration changes from that owner. Other players see an access-denied screen. Multiple projectors may be active at once, including Lite projectors.

### Configure the protection field

Right-click your projector to open its panel. You can:

- switch the field on or off;
- choose a **dome/sphere**, **cube** or **cylinder**;
- set radius from **1 to 128 blocks**;
- choose hostile mobs, passive/neutral mobs, players and dangerous entities as filters;
- set contact damage, including lethal damage;
- choose subtle translucent, invisible, glass or a registered custom block appearance;
- allow specific players, UUIDs, entity registry IDs or entity classes.

Separate allowlist entries with semicolons. Prefixes are `player:Name`, `uuid:UUID`, `entity:modid:id`, and `class:package.ClassName`. Bare names, UUIDs, entity IDs and class names are also accepted.

The field rebuild only places its physical blocks in air. Existing terrain, machines, liquids, containers and decorations are preserved; the mathematical boundary still applies where its surface passes through an existing block. Authorized players and entities can pass through. The owner and allowlisted entities do not take field damage. Unauthorized mining and explosions affecting boundary blocks are blocked. Items and experience orbs are not field targets; the dangerous-entity filter covers threats such as primed TNT, TNT minecarts, arrows, fireballs, thrown potions and Ender Pearls.

The projector owner receives private J.A.R.V.I.S. messages about unauthorized access, invasion attempts, eliminations, allowlisted player entry/exit and relevant boundary block activity.

### Bracelete and Iron Legion hangar

The **Iron Legion Command Bracelet** is in the JARVIS Home creative tab. Hold it and right-click the top of a solid floor to register a hangar. The mod places ten Fisk **Holographic Display Stands** in a line with one empty block between them; it checks every target before placement and does not replace existing blocks. The stands visibly wear the ten configured suits. Their inventory is cleared only while the corresponding suit is deployed or piloted, then restored when it returns.

Keep the bracelet anywhere in your inventory and press **G** to call or recall the Legion. Press **H** to call one random available suit without audio; press H again after exiting the suit to return that same roster slot. If G has already called the Legion, H detaches one unit and G continues with the other suits. Rebind either key under **Options → Controls → JARVIS Home**. The server checks bracelet ownership and the hangar's owner UUID before acting. The server allows at most two active J.A.R.V.I.S. units/missions at once and uses a 12-second cooldown between cycles.

Only the hangar owner can enter a suit or interact with the registered stands. Sentry Mode returning an armor as an entity transfers control back to J.A.R.V.I.S. Pilot death, disconnect, or manual removal of tagged armor pieces removes the remaining tagged pieces without drops and restores that roster slot. Hangar removal is blocked while any suit is deployed or piloted. To move the hangar, wait until all suits return and exit any suit, then hold the bracelet and right-click one of its stands; all ten stand inventories are cleared before the stands and registration are removed.

The configured SIND suits are:

```text
sind:ironlegiondrone
sind:mark7
sind:mark32
sind:mark39
sind:mark42
sind:mark46
sind:mark47
sind:warmachine_mk2
sind:warmachine_mk3
sind:warmachine_mk4
```

On the ground the armors use Minecraft's land navigation and turn off flight to follow the owner from varied, spaced positions. When the owner is airborne, they turn on Fisk flight and move using Minecraft block collisions. A solo suit flies to a spot in front of the player, lands and faces the same direction so its back faces the player for entry. They engage nearby hostile mobs and the mob the owner attacks; units from the same hangar cannot hurt one another. Target discovery is throttled to every 10 ticks. Once selected, a hostile target stays pinned until it dies, despawns or changes dimension. Pursuit pauses while its chunk is unloaded and resumes when it loads; chunks are never force-loaded. Destroyed Legion units are recreated during an active mission. On recall, logout or recovery after a restart, the service removes tagged units and restores stands when their chunks load.

The four included MP3s play for G Legion call/arrival/recall/return. Solo H calls and recalls are silent. The server sends each clip to nearby clients once; each client queues playback and applies light distance attenuation.

### JARVIS Home limitations

- Fisk armor control uses a reflection bridge for the 1.7.10 Fisk/SIND APIs. Use the matching versions on server and clients.
- The armor behavior is controlled server-side; rendering and MP3 playback happen on clients.
- Gameplay behavior should be verified in a real server with the same Fisk/SIND versions as the clients.

## Automatic World Backup

Open the menu with **B**, configurable under **Options → Controls**. All players can view the status; only server operators with command permission level 2 can change settings.

- Automatic backups start disabled; the default interval is 12 hours.
- The allowed interval is 1–720 hours.
- On schedule the server runs `save-all`, briefly pauses autosaving while it snapshots the world directory, then restores saving.
- The snapshot includes world dimensions, player data and mod data. `session.lock` is skipped.
- If WinRAR is available on the server, the archive is `.rar`; otherwise the mod uses Java's native `.zip` support.
- Archives are placed in a sibling `<world-name>_backups` folder with a date/time in the filename.
- The previous archive is removed only after a new archive succeeds, leaving the latest successful backup.
- The server broadcasts start, success, warning and error messages. The latest-backup timestamp is saved with world data.

A backup is not proven until restored successfully; keep separate copies of valuable worlds.

## Build from source

Use a Java 8 JDK. Each mod has its own Gradle wrapper and ForgeGradle build:

```powershell
cd ForceField
.\gradlew.bat reobf

cd ..\WorldBackup
.\gradlew.bat reobf
```

The distribution files are `ForceField/build/libs/forcefield-1.2.0.jar` and `WorldBackup/build/libs/worldbackup-1.0.0.jar`. Use `reobf`; a plain `jar` task leaves development mappings and can crash Forge at runtime. JARVIS Home 1.2.0 is a local candidate until its in-game multiplayer behavior is validated.

## Repository map

- `ForceField/`: JARVIS Home mod source, resources and its detailed [README](ForceField/README.md).
- `WorldBackup/`: independent world backup mod source and [README](WorldBackup/README.md).
- [`CHATGPT.md`](CHATGPT.md): architecture, multiplayer rules and maintenance notes for contributors and future handoffs.

Contributions should preserve the 1.7.10/Java 8 target, the server-authoritative multiplayer model and the independent build of each mod.
