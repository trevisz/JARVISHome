## JARVIS Home 1.2.0

- Restored the ten selected SIND armor suits on their Fisk display stands; stands remain in place and empty only while their suit is deployed or being piloted.
- Added the configurable solo armor key (default **H**). It calls one random available suit without audio; pressing it again after leaving the suit recalls that same roster slot.
- **G** calls the Legion with all other available suits, including when one suit is deployed solo. Calling H during an active Legion detaches one unit from its formation.
- The hangar owner can enter a Legion suit. When Sentry Mode returns it as an entity, J.A.R.V.I.S. resumes control. Non-owners cannot enter or access the registered display stands.
- Tagged armor is removed safely when a pilot dies, disconnects, or manually removes the pieces. No suit items are dropped; the roster slot is restored on the stand.
- Hangar removal is blocked while suits are away or piloted. Removing a safe hangar clears stand inventories before deleting the stands, so armor never drops.
- Hostile targets remain selected until killed, despawned, or moved to another dimension. Pursuit pauses when their chunk unloads and resumes when it loads; the mod does not force-load chunks.
- Added recovery for interrupted deployments and limited concurrent J.A.R.V.I.S. units to reduce duplicate spawns and server load.

## Downloads

- `forcefield-1.2.0.jar` — JARVIS Home projectors, protection fields and Iron Legion hangar integration.
- `worldbackup-1.0.0.jar` — automatic world backups.

Both are Forge 1.7.10 / Java 8 builds. Install JARVIS Home on the server and every client. Fisk's Superheroes and the SIND heropack are needed on both sides for Legion features.
