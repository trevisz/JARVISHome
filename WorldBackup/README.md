# Automatic World Backup

An independent scheduled world backup mod for **Minecraft 1.7.10**, **Forge 10.13.4.1614**, and **Java 8**.

## Download and install

Download `worldbackup-1.0.0.jar` from [GitHub Releases](https://github.com/trevisz/JARVISHome/releases). Install the same JAR on the Forge server and each client. In multiplayer, backup jobs read and write the server's world folder; installing only on a client does not back up that client's files.

## In-game menu

Press **B** to open the menu. Change the binding under **Options → Controls**.

- Initial state: disabled.
- Default interval: 12 hours.
- Valid interval: 1–720 hours.
- Connected players can view state and last successful backup time.
- Only operators with command permission level 2 can enable/disable the service or change the interval.

Singleplayer uses its integrated server, so the same server-side service runs there.

## Backup lifecycle

1. At the configured interval, the server executes `save-all`.
2. It temporarily disables automatic saves while copying a snapshot, then restores saves when the copy completes.
3. The snapshot contains the complete world directory, including dimensions, player files and mod data; `session.lock` is omitted.
4. A worker compresses the copy. WinRAR CLI is used when found on the server; otherwise Java creates a ZIP archive.
5. Output is written beside the world directory into `<world-name>_backups`, with a timestamped filename.
6. The old archive is deleted only after the new archive was created successfully, preserving the most recent successful backup.
7. The server broadcasts start, success, warning and error messages. The last-backup time is stored in world data.

The archive path and WinRAR availability are determined by the server's operating system and installation. Verify important backups by restoring them into a separate test world.

## Build

With Java 8, run from this directory:

```powershell
.\gradlew.bat reobf
```

Use `build/libs/worldbackup-1.0.0.jar` for Forge. Do not distribute the raw `jar` task output; `reobf` applies the runtime mappings. See the root [README](../README.md) and [`CHATGPT.md`](../CHATGPT.md) for the combined project docs and contributor notes.
