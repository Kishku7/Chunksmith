# Chunksmith Changelog

## [Unreleased]

## [5.2.2]

Test build, Fabric 26.4 only.

### Added
- A tick timer for Chunksmith's own work on the server thread. A log line starting `Chunksmith tick timer:` is written
  when that work reaches 50 ms in one tick, and when a whole tick cycle on a dedicated server takes 600 ms or more.

## [5.2.1]

For every Fabric, Forge and NeoForge build that fills Xaero's World Map. The plugins are unchanged.

### Added
- Xaero's World Map: `/csclient set map-fill false` stops Chunksmith filling the map. Distant Horizons and voxy are
  fed as before. Applies from your next join. Map areas already filled stay. After changing it, the next join sends
  the stored LOD to your renderers once more.

## [5.2.0] - 2026-12-29

For every Fabric, Forge and NeoForge build that fills Xaero's World Map. The plugins are unchanged.

### Added
- Xaero's World Map: the far terrain Chunksmith adds is now drawn in the background, nearest first, so it is already there
  when you open the map. In a cave layer, including the Nether, the layer you are in is drawn. It pauses while the game is
  short of memory. `/csclient set map-background-draw false` turns it off.
  A region rewritten while World Map still holds it in memory can get its new picture only when you open the map; this
  was seen on a first visit to the Nether.
  Not tested on NeoForge 26.4: no World Map build for it was on hand.

### Fixed
- Xaero's World Map: a region World Map had drawn earlier and no longer held in memory kept its old picture after
  Chunksmith added terrain to it.

## [5.1.10] - 2026-12-23

### Fixed
- Distant Horizons and voxy: after leaving a server or world and joining again without restarting the game,
  Chunksmith reused biomes from the previous connection. Distant Horizons saved them as blank, showed them
  wrong and filled the log with `Null biome string deserialized`. Areas already saved that way stay blank
  until they are sent to Distant Horizons again.

## [5.1.9] - 2026-12-22

### Fixed
- Minecraft 26.4 (Fabric and NeoForge): Chunksmith did not recognise chunks already saved to disk, because
  26.4 renamed the chunk field `Status` to `status`. Re-running a pregen after a restart went through
  every chunk again instead of skipping it, and a finished run could report `VERIFICATION FAILED` although
  the chunks were on disk.

## [5.1.8] - 2026-12-22

For every supported Fabric, Forge and NeoForge build. The plugins are unchanged. Versions that were on 5.1.1 or 5.1.2 also receive the later shared changes listed below.

- Added: `/cs set serverRendererWarning false` (`serverRendererWarning` in `config/chunksmith/config.json`) turns off the startup error about an LOD renderer on a dedicated server, for servers that run one on purpose. It is on by default. Fabric, NeoForge and Forge; the plugin never shows this error.
- Fixed: opening a single-player world with world-enter pregen on set the day count back to 0 and the time to dawn, every time the pregen was offered. The clock is no longer changed. Days already lost are not recovered.
- Added: when the heap guard releases a hold it now logs one line saying how long the hold lasted, so its cost can be read from the log.

## [5.1.6] - 2026-12-19

For the Minecraft 26.4 builds only (Fabric and NeoForge carry the same number). Every other build is unchanged.

- Added: when a run is held up because the server is falling behind, Chunksmith now samples what the server thread is doing for a few seconds and reports it in the
  console and log when it auto-pauses. It names a cause only when one kind of work (commands, chunk work, Chunksmith, or one named mod) accounts for at least 70%
  of the samples. Otherwise it says the cause is not identified and shows the counts and the most common code, and it never guesses.
- Added: `/cs debug lag` samples the server thread for 10 seconds and prints the same report. It also works on a healthy server, where it should report that the server
  thread is mostly waiting.
- Not available on Folia (no single server thread). The report was tested on Fabric 26.4.1 and loads and runs on NeoForge 26.4; the report printed at a real auto-pause
  has not been seen live yet.

## [5.1.5] - 2026-12-19

For the Minecraft 26.4 builds only (Fabric and NeoForge now carry the same number). Every other build is unchanged.

- Added: a long LOD install on the client (12 regions or more) now prints a status line every 2 minutes, in the log and in chat: regions done, chunks, speed and a rough time left, plus a line when it finishes. Short installs stay quiet in chat.
- Changed (NeoForge): the NeoForge 26.4 build is rebuilt and tested against NeoForge 26.4.0.19-beta (was 26.4.0.0-beta), and an error that could be thrown when a player left the server on an older 26.4 beta is fixed. It still runs on every NeoForge 26.4 build. These two changes were built as 5.1.3 and 5.1.4 and are published here as 5.1.5.

## [5.1.4] - 2026-12-11

For the Minecraft 26.4 NeoForge build only. Every other build is unchanged.

- Fixed: the 5.1.3 build for NeoForge 26.4.0.19-beta and newer could throw an error when a player left the server on an older 26.4 beta. It now runs on every NeoForge 26.4 build.

## [5.1.3] - 2026-12-11

For the Minecraft 26.4 NeoForge build only. Every other build is unchanged.

- Changed: rebuilt and tested against NeoForge 26.4.0.19-beta (was 26.4.0.0-beta). There is no change in behaviour, and the jar still loads on every NeoForge 26.4 build.

## [5.1.2] - 2026-12-11

For Forge 1.21.1 and 1.21.11 only. Every other build is unchanged.

- Fixed: a pregen on a Forge 1.21 server saved only part of the area as LOD data, leaving a large hole in the far terrain that
  clients receive. To fill the hole in an existing world, update the server and run the same pregen again.

## [5.1.1] - 2026-12-10

For Minecraft 1.20.1 to 26.2 only. The 26.3 and 26.4 builds and the plugins are unchanged and stay on 5.1.0.

- Fixed: Xaero's World Map never showed the server's far terrain on Minecraft below 26.3. Chunksmith wrote its map files in the
  26.3 format, which older World Map versions move into a `..._backup_0` folder without reading. They are now written in a format
  every World Map reads, and each client is given the far terrain again once, by itself, after updating.
- Fixed: on Fabric 1.20.1, 1.21.1 and 1.21.11 and Forge 1.20.1, "the Xaero's World Map hooks failed" was logged, map files could not
  be refreshed while playing, and `/csclient xaero map` did not work.

## [5.1.0] - 2026-12-10

- Added: `lodExcludedDimensions` (`lod-excluded-dimensions` in `config.yml` on Bukkit/Paper) lists dimensions Chunksmith builds no LOD
  data for, from pregens or explored chunks. For example `/cs set lodExcludedDimensions the_end`, or `"nether,end"` in quotes for a list
  or for a mod's dimension id. `none` (the default) excludes nothing. LOD already stored for a dimension is kept; `/cs lod reset` removes it.

## [5.0.0] - 2026-12-08

First release of the 5.x line, for Fabric, Forge, NeoForge and Paper. Highlights: the server's LOD terrain fills Xaero's World Map
(including a roofed Nether), the LOD client on Forge 1.21.1 and 1.21.11, `/cs lod reset`, a countdown with Cancel before the
world-enter pregen, Distant Horizons hole fixes, and Minecraft 26.4 on Fabric and NeoForge. Details below.

Not rebuilt for 5.0 (they stay on 4.9.0): Minecraft 1.20.4, 1.20.6, 1.21.4, 1.21.5, 1.21.8 and 1.21.10.


- Added: the single-player world-enter pregen now waits 30 seconds before it starts ("Pregen starting in: 30 seconds"), with **Start Now** and
  **Cancel Pregen** buttons. **Cancel Pregen** is also on the progress screen, next to **Enter World Now**; it stops the run, where **Enter World Now**
  leaves it going in the background. Cancelling skips it for that load only: it is offered again the next time the world is loaded. Pressing Escape
  cancels during the countdown and enters the world during the run.

- Fixed: a server's LOD store reset while a player was away could leave the old terrain on their Xaero World Map. The client dropped its cache at the
  join, but World Map had not finished opening the world, so no tiles were removed and nothing tried again. The removal now waits until World Map is
  ready (and holds new tiles of that dimension back until it has run); if the player leaves first, it runs on their next join.

- Fixed: a client could discard a stale LOD cache twice at the same moment, when the sync poll and the region index noticed it together. The later pass could delete files the earlier one had already started fetching again. Only one discard runs at a time now.
- New: the server now tells clients when its LOD store is not the one they cached. Every dimension's store carries a generation id, sent with every index and sync summary; a client whose cache came from a different generation discards that dimension (cached regions, the record of what it gave the renderer, and the map tiles Chunksmith wrote, leaving everything you explored) and fetches it again, and says so in the log. A cache an older build made has no recorded generation and is discarded once. Before this a client could only guess from per-region hashes, so a wiped and regenerated Nether left clients holding the old one. Distant Horizons cannot be emptied from outside, so it keeps its copy until the new store replaces it chunk by chunk.
- New: `/cs lod reset` (the dimension you are in) and `/cs lod reset all` clear the server's LOD store, give it a new generation and push the reset to every connected client at once. A server also resets a dimension's store by itself at startup when the world data it describes is gone (a deleted Nether folder), and deleting the store folder is a reset too. Works on the mod and on the Paper plugin; an older client ignores the message and picks the change up from the next sync.
- New: the multiplayer LOD client now runs on Forge 1.21.1 and 1.21.11, so a Forge player on a Chunksmith server gets the far terrain on Xaero's World Map and the server can serve it. There is no Distant Horizons or Voxy build for Forge on those versions, so the map is the only renderer there. This needed a channel built on Forge's newer network API.
- Fixed (plugin): `/cs inhabited` and `/cs horizon` had no permission node in `plugin.yml`, so a permission plugin could not grant them by name. Both are declared now (op by default), in the `chunksmith.command.*` namespace and the legacy `chunky.command.*` one.
- Fixed: holes in Distant Horizons terrain after a disconnect or a join where DH was still starting. Leaving the server while a region was being
  pushed sent the rest of it into a Distant Horizons level that had already closed, and the region was still recorded as injected, so every later join
  skipped it. A join before DH was ready fed only the other renderers and kept DH from being fed for the rest of the session. A region DH did not
  take is now handed back and pushed again at the next sync (at most three times per session), a closed DH level is no longer treated as ready, and
  DH is fed once it is up. Everyone with DH installed is reset once on the first join after updating, so holes an earlier build left are repaired
  automatically; nothing to run. Without DH nothing is reset.
- New: `/cs inhabited <ticks|off>` sets how long chunks must have been inhabited to survive a `/cs trim` (only chunks inhabited at most that many ticks
  are deleted). The wiki already described this command; it did not exist, `inhabited` was only a trailing argument of `/cs trim`
  (mod_support #55). `/cs trim ... <inside|outside> <ticks>` still works and wins over the setting. The setting lasts until `off` or a restart.
- New: a vanilla Nether, the one with a bedrock roof, now reaches Xaero's World Map too. World Map shows it through cave layers (one per 16 blocks of height),
  so the Nether's far terrain is written as eight layers per region, drawn the way World Map draws a cave: the first floor below the ceiling over your head.
  A Nether without a roof (a data pack that removes it) is still mapped as an ordinary surface. Existing Nether records are fed again once, because the
  earlier build skipped a roofed Nether and still counted it as done.
- Fixed: the Xaero World Map import said "injecting ... into xaero-world-map" for the Nether, where it was skipped, so a finished sync
  read as "0 region files written" with no explanation. The done line and `/csclient xaero status` now say why a region was left out.
- Fixed: the world-enter pregen no longer lets the insomnia counter run while the world is frozen. A frozen world still ticks its players, so a long pregen
  counted as days awake and phantoms spawned at once on entry. The counter ("time since rest") is held at its value from the start of the freeze
  (mod_support #54).
- Fixed: a javac `dangling-doc-comments` warning in `CsLodMessages`.
- Fixed: the server no longer rewrites an LOD record whose bytes have not changed. A second pregen pass or a reloaded chunk used to append the same data and move the
  region file's timestamp, which is what clients compare, so every client re-downloaded and re-injected regions that had not changed.

## [5.0.0-alpha.1] - 2026-11-17

First build of the 5.x line (branch `main`). Test build, Fabric 26.3 only; not published.

- New: Xaero's World Map shows the far terrain a server's LOD store holds. A client with World Map and Chunksmith,
  joined to a Chunksmith 5 server, now downloads the same LOD data voxy and Distant Horizons use (no renderer needed)
  and writes it into World Map's own region files, so the full-screen map fills in far beyond what the client has
  loaded, and keeps filling in as the server's pregen grows. World Map's own tiles, made from chunks you really
  loaded, are never replaced. It works the same for a server that keeps its chunks and one running the LOD horizon
  (where the far ring is never saved), because the map is built from the LOD records and not from region files.
- New: `map-radius-blocks` (default 2048) in `config/chunksmith-lod.properties`, also `/csclient set map-radius-blocks <n>`:
  how far from you the map is filled. A region is about 5 MB, so 2048 is up to roughly 300 MB.
- New: `/csclient xaero status` and `/csclient xaero map [zoom]` (zoom 0.1 shows a few thousand blocks).
- Singleplayer: World Map maps only chunks that are saved there, so the LOD horizon now refuses to run in singleplayer
  when World Map is installed, and says to pregen without it (`/cs horizon 0`). Nothing else changes in singleplayer.
- Protocol: the client hello gains one trailing byte (`hasMap`). A 4.x client and a 5.x server, or the reverse, still talk;
  a map-only client needs a 5.x server.
- Not yet: the Nether (World Map shows it through height-chosen cave layers, which this build does not write; the Nether is
  skipped rather than mapped wrongly) and cave layers underground in any dimension. Singleplayer is unchanged.
- Fixed: a client with neither Distant Horizons nor voxy no longer fails with a missing-class error after an injection.

## [4.10.1] - 2026-11-17

- Fabric 26.4 jar re-pinned from Minecraft 26.4-snapshot-8 to 26.4-snapshot-10. Snapshot jars load only on the exact
  build they were made for, so the 4.10.0 jar does not run on snapshot-9 or snapshot-10. Everything else is unchanged
  from 4.10.0, including the 26.4 permission and command behavior listed there. Other cells are unchanged.

## [4.10.0] - 2026-11-16

- New: Fabric support for Minecraft 26.4-snapshot-8. This is a pre-release Minecraft build, so the jar is built
  for that exact snapshot and published as a beta; it will not load on any other 26.4 build. NeoForge has not
  released a 26.4 build yet, so there is no NeoForge jar for it. Other cells are unchanged.
- Minecraft 26.4 rebuilt how commands are registered, and three things follow for the 26.4 jar only:
  - `/cs` permission checks no longer use fabric-permissions-api (LuckPerms nodes), because that library cannot
    work with the new command source and has no 26.4 release yet. `/cs` is allowed for operators (game master),
    and always on a singleplayer world, exactly as before. Per-player permission nodes return when the library does.
  - `/cs` now shows in tab-completion for everyone, but running it still needs the same permission and says so
    when refused. Minecraft 26.4 no longer lets a mod hide a command per player.
  - The legacy `/cslod` stub that told 3.x clients to update is not registered, since no 3.x client exists for 26.4.
- Verified on a 26.4-snapshot-8 dedicated server (boot, `/cs` commands with arguments, and a 96-block pregen) and on
  a 26.4-snapshot-8 client driven into a singleplayer world: the world-enter progress screen showed and its
  button released the world, `/cs` and `/csclient` commands ran, and the world rendered. Not verified: the
  auto-pause gate, multiplayer, and Distant Horizons / Voxy (neither was installed).

## [4.9.0] - 2026-11-11

- New: a pregen now says so while it is still scanning. Before the first chunk is counted, Chunksmith reads the
  region files to find chunks that already exist. On a large area that is mostly generated this can take minutes,
  and until now the task showed "0 chunks, 0.0 cps" and no boss bar, which looked like a hung task. The boss bar
  now reads "<world> | scanning existing chunks...", and `/cs progress` and the console say the same, until the
  scan finishes and the normal progress takes over. Applies to every loader and the Bukkit/Paper/Folia plugin
  (the plugin has no boss bar; it gets the console and `/cs progress` message).
- New: the server console now names the player on every line about a player's LOD transfer. The backchannel used
  to log only an IP address, and only when a response stalled; it now says which player, and prints one summary line
  per player when a transfer run finishes ("sent Kishku7 79 LOD files (89.8 MB) over the backchannel in 12s"), instead
  of nothing. A backchannel error while serving a player names them too, as does the failure to send a player a
  client-setting message. One line per run, not per file, so a large download does not flood the log. Applies to
  every loader and the Bukkit/Paper/Folia plugin. Injection into Distant Horizons or Voxy happens on the player's own
  machine, so it appears in their client log, not the server's.
- New: the server console now names the player who started, paused, continued or cancelled a pregen, started a
  trim, or changed a setting with `/cs set` ("Kishku7 started the task for minecraft:overworld (square, centered at
  0, 0, radius 2500)."). A command typed at the console itself needs no line, so none is added.
- New: injection reports. After a client finishes putting a batch of the server's LOD into Distant Horizons or Voxy,
  it tells the server how many chunks went in, and the server console says so by name ("Kishku7 injected 4,200 LOD
  chunk(s) into distant-horizons"). Injection happens on the player's own machine, so this is the only way the server
  can see it. A client sends it only to a server that says it wants it, so a 4.9.0 client against an older server, and
  an older client against a 4.9.0 server, both work exactly as before and simply report nothing. The LOD protocol
  version is unchanged, because it must match exactly and a bump would have broken every mixed pair.
- New: `/cs lod clients` lists every online player with whether their client speaks the LOD protocol, which renderer
  they have, how they are being served (backchannel or in-band), how much has been sent to them, and what they report
  having injected. Works on every loader and on the Bukkit/Paper/Folia plugin.
- Includes the 4.8.1 boss bar fix for NeoForge before 26 and Forge (mod_support #53) on every cell.

## [4.8.1] - 2026-11-09

- Fixed: the progress boss bar never appeared on NeoForge before 26 or on any Forge version (mod_support #53).
  The bar was wired up and listening, but the class that stands for a world on those builds was missing one
  marker the boss bar checks for, so it quietly skipped every update. Fabric and NeoForge 26 were not affected.
  Rebuilt for NeoForge 1.20.6 to 1.21.11 and Forge 1.20.1 to 1.21.11 only.

## [4.8.0] - 2026-10-27

- New: the world-enter pregen can cover a shape other than a circle (mod_support #51). Set
  `worldEnterPregenShape` to `circle` (the default), `square`, `diamond`, `hexagon`, `pentagon`, `triangle` or
  `star`; in the config file or with `/cs set worldEnterPregenShape square`. The radius is the distance from the
  centre to the farthest point, so a square of radius 4096 reaches 4096 to each side and is larger than the circle.
  A world that already finished a circle is not treated as done for a square: its corners were never generated.
- New: the world-enter pregen can cover the Nether and the End as well (mod_support #52). Set
  `worldEnterPregenDimensions` to `overworld` (the default), `nether`, `end`, a comma-separated mix such as
  `"overworld,nether"` (the quotes are needed at the command), or `all`. They run one after another behind the same
  screen, which names the one in progress, always in the order overworld, Nether, End. Each dimension remembers on
  its own that it is finished, so adding the Nether to a world that already finished the overworld runs only the
  Nether. The Nether and the End are centred on their own origin: the configured centre is an overworld position.
  If you press "Enter World Now" the dimension in progress keeps running in the background and the ones after it
  start the next time you load the world.

## [4.7.0] - 2026-10-27

- Fixed: LOD downloads over the fast path (the backchannel) failed with HTTP 404 for every region when the
  server sits behind a reverse proxy, Velocity or a Docker port mapping, and the client fell back to the
  slow in-band channel (mod_support #50). The download token was tied to the IP the player joined from, and
  behind a proxy the download request arrives from the proxy's address instead. A token now belongs to the
  player alone and lasts for as long as they are connected. Knowing someone's name or UUID still gets you
  nothing: the token is 256 random bits the server hands that player over their own game connection, and it
  stops working the moment they leave.
- New: once a client has everything within its own render radius, the server keeps sending it the LOD
  beyond that radius, nearest first, doubling the distance on each sync poll until it holds what the server
  has, up to 16384 blocks (mod_support #45). What the player needs now is served first, exactly as before,
  and the next ring is only sent when the client is idle, so it never competes with the first download.
  It is on by default. Turn it off with `/cs set lodBackgroundSend false` (`lod-background-send: false` on
  Bukkit/Paper) to serve only the area a client's renderer draws around where it stands.

## [4.6.0] - 2026-10-13

- New: LOD for the ground players explore. Until now only a pregen added LOD, so anywhere a player went
  past the pregenerated area stayed blank in everyone's distant view. Now every chunk a player loads is
  added to the server's LOD the first time it is saved (or, on Bukkit/Paper, unloaded), and connected
  players receive it within about a minute without relogging (mod_support #46). It is on by default, in
  single player too, and can be turned off with `/cs set lodFromExploredChunks false`
  (`lod-from-explored-chunks: false` on Bukkit/Paper). Chunks already in the LOD store are skipped, so a
  pregenerated area costs nothing extra. `/cs lod status` shows how many explored chunks were added.
  Works with C2ME (tested). Not covered: Moonrise, which replaces the whole chunk system; there a pregen
  is still the way to add LOD.

## [4.5.1] - 2026-10-12

- The startup message about LOD storage now says about 5 KB per chunk (measured 2026-10-12 on
  9,409 chunks), not 12 KB. Nothing about the store changed; the old figure overstated it.
- When LOD downloads over the fast path fail, the client now says why: the first failure's cause is
  printed after the "LOD: done" line and shown in the download status. Before, only the "failed"
  count went up, with no error anywhere (mod_support #48).
- Fixed: when LOD downloads over the fast path all failed, the client only switched to the slower
  in-band channel after trying EVERY region. With requests hanging to their 60-second timeout that took
  about an hour, so LOD never arrived. It now switches after the first four fail with nothing received,
  within about a minute (mod_support #48). A busy server (HTTP 429) does not count.
- Fixed: the client no longer starts an in-band transfer while leaving a server, and the "accepted a
  connection but served nothing" warning names the real port instead of 0.
- Fixed (server): a download whose receiver stops reading (a PC that lost power, a dropped Wi-Fi link) is
  now closed after 30 seconds without progress. Before, each one held one of the backchannel's four
  threads for up to a quarter of an hour, and four of them stopped downloads for every player.
- Fixed: on a Bukkit/Paper server (which has no in-band channel), a client that fell back to in-band
  waited for an answer that never came and stopped syncing for the rest of the session, so it never tried
  the fast path again either. The client now gives up an unanswered in-band request after 60 seconds and
  tries the backchannel again at the next sync, so LOD arrives as soon as the backchannel works.
- Fixed: when the client fell back to in-band, the next sync could start a second in-band transfer of the
  same regions while the first was still arriving. The two mixed their pieces and the client then failed
  to read the region ("incorrect header check"), so that LOD never showed.

## [4.5.0] - 2026-10-09

- New: while a pregen is running on a server, players already connected now get the new LOD about a
  minute after it is generated, without moving. Before, someone standing still waited for the 5-minute
  sync (mod_support #45). Works with 4.x clients; only the server needs updating for this part.
- Fixed: in single player with Voxy, Chunksmith fed Voxy directly as it generated AND sent the same LOD to
  itself again over the slow in-band path, re-sending every growing region during a pregen. The second
  copy is gone: single player now only catches up, once per session, on LOD Voxy has not had yet.
- Fixed: a world-enter pregen that finished could still fail to mark the world as done, so it ran
  again the next time the world was loaded. The last chunk's progress could arrive after the
  "finished" signal it was meant to come before.
- Changed: the world-enter pregen now centres on where you spawn by default, not on 0,0. A mod that
  moves spawn (Village Spawn Point, for example) used to send it thousands of blocks away. The new
  default, `worldEnterPregenCenter` = `auto`, leaves any world that already finished a world-enter
  pregen centred where it was, so nothing you already generated moves. `origin`, `spawn` and `x,z`
  still work if you set them.

## [4.4.1] - 2026-10-08

- Fixed: a crash a few seconds after entering a world or starting a server with Very Many Players
  (VMP) installed (mod_support #44). A diagnostic read a chunk-level tracker that VMP replaces; it now
  reads each chunk's own level, which works with or without VMP.
- That diagnostic no longer runs in the background at all. Its lines in `/cs debug` are worked out
  when you run the command.
- Only the 1.21.11 and 26.x jars change; no other version had this diagnostic.

## [4.4.0] - 2026-10-01

- New: LOD horizon. `/cs horizon <radius>` pregens normally inside the radius; past it, chunks are
  generated only for their LOD and are not saved, so a huge LOD pregen no longer fills the disk
  (mod_support #39). Multiplayer LOD downloads work the same. `/cs horizon off` turns it off, and
  `worldEnterLodHorizon` does the same for the world-enter pre-gen (default off).
- Two chunks past the horizon are still saved, so trees and lakes on the edge are not cut in half.
  Chunks a player goes near are always saved.
- Works wherever Chunksmith builds LOD. Not available with Moonrise, or with C2ME's experimental
  `gcFreeChunkSerializer`; the command says so. On Paper, some partly generated chunks at the edges are
  still written.
- Built against NeoForge 26.1.2.112, 26.3.0.39-beta, 21.1.252 and 21.4.158.

## [4.3.7] - 2026-09-27

- New setting `worldEnterLod` (auto, on or off; default auto) replaces `debugWorldEnterSkipLod`: on auto, the world-enter
  pre-gen builds LOD data when Distant Horizons or Voxy is installed, and the log says which it chose.

## [4.3.6] - 2026-09-26

- Big modpacks no longer see the world-enter pre-gen speed up and slow down over and over: cached
  chunks are released as soon as memory runs short (mod_support #37).
- New debug setting `debugWorldEnterSkipLod` (off by default) skips LOD building during the world-enter pre-gen.

## [4.3.5] - 2026-09-25

- Fixed the world-enter pre-gen slowing to a crawl after about an hour: finished chunks now unload
  while the world is frozen instead of piling up in memory, and generation is faster (mod_support #37).

## [4.3.4] - 2026-09-24

- Fixed a pre-gen that could stop for good while the world was frozen, until you entered the world
  (mod_support #37).
- The auto-pause warning now only appears when an auto-pause can actually happen.
- Singleplayer no longer warns about opening a network port.
- Forge jars no longer list Minecraft versions Forge cannot run (1.20.5, 1.21.2, 1.21.9).
- Built against NeoForge 26.3.0.16-beta and Forge 1.21.5-55.1.14.

## [4.3.3] - 2026-09-20

4.3.2 stopped the pre-gen latching forever. It did not stop it pausing OFTEN, and on a two-core
client the run settled into a fixed-period pause/resume/fail cycle instead. Reported on
mod_support #36 by the reporter of #33, who confirmed the latch is gone and that the run now
"pauses too often. Thus slowing down pregeneration."

**A resumed run kept its narrow start for about one sample.** It came back below the width that
failed, as intended -- and then reset its slow-start threshold to the CONFIGURED CEILING, which is
the value that decides how fast it is allowed to widen again. Below that threshold the recovery
path may climb eight steps per sample, so a run resumed at a width of 1 was permitted to burst
straight back toward a ceiling of 200 and into the wall that had just stopped it. Resuming narrow
bought nothing. A resumed run now inherits the width that FAILED as its threshold, so the climb
stops where the evidence stops.

**The resume grace no longer answers the third failure the same way it answered the first.** It was
a flat five seconds, which is the right answer to a passing autosave and the wrong answer to a
machine that has already failed at this repeatedly -- it is what let the oscillation sustain
itself. It now doubles on each consecutive auto-pause, bounded by the pause-side grace and by 60
seconds. Only a width HELD healthily clears the escalation: coming back is not success, staying
back is.

**Two log lines were stating the wrong number.** The auto-pause notice and the auto-resume notice
both printed the PAUSE grace where they meant the RESUME grace -- so a run that came back after
five seconds announced it had waited two minutes. Both now print what they actually waited, and
the pause notice says which repeat it is.

**The below-floor clock was decoupled from the resume clock.** It had been read off the resume
grace doubled, which was harmless while that was a constant and would have become a trap the
moment it started escalating: being more patient about resuming would silently have made the
controller slower to narrow.

## [4.3.2] - 2026-09-19

A pre-gen that auto-paused could never start again on a modest machine, and said nothing at all
while it sat there. Reported on mod_support #33: a run stopped at 5.08% with the CPU idle and
"no warnings, no errors, nothing" in the log. 4.3.1 fixed a different bug in the same area -- it
stopped a stopped run being RECORDED as finished -- and did not touch the stop itself.

**Server operators: two of these change behaviour on a healthy dedicated server too, not only on a
weak client.** An auto-pause now ends in seconds rather than minutes, and a struggling run narrows
its dispatch width below 8 where it previously stopped instead.

### Fixed

- **A paused pre-gen could not resume on a machine whose tick cost exceeds 55ms.** The resume test
  was two hard-coded numbers -- `mspt <= 55` and `heap < 70` -- while the PAUSE side is entirely
  relative: heap from `throttleMaxHeapPercent`, and tick from the adaptive `TickBudget` target,
  which is allowed as high as the 150ms ceiling. The two sides were answering different questions,
  so on any machine whose own baseline tick cost is above ~55ms the resume condition was
  unreachable by construction. Stopping even made it LOOK further away than it was: once dispatch
  halts, the baseline re-learns what the machine costs on its own and the effective target rises to
  meet it -- the run has become sustainable -- while the fixed 55ms test keeps asking the machine
  to be faster than it has ever been. Both arms now use the pause side's own references.
- **A pause could not be short even in principle.** Pausing and resuming shared one grace setting,
  120 seconds by default. That patience is right on the way IN, where it stops an autosave killing
  a healthy run, and wrong on the way OUT, where it costs the whole run. The resume side now has
  its own grace, capped at 5 seconds.
- **Auto-pause fired while there was still room to simply slow down.** It triggered on elapsed time
  alone, with no test for whether narrowing had been tried. It now requires the dispatch width to
  be at its minimum first, and the width can fall below the comfort floor of 8, one step at a time,
  before stopping is considered at all. A resumed run reopens at half the width that failed rather
  than climbing straight back into the wall it was stopped by.
- **The whole mechanism was silent.** Every notice auto-pause had went to the console sender -- a
  chat channel, not the log -- so on a client-hosted world nothing was written down anywhere, and a
  stop was indistinguishable from a hang. It now logs the countdown starting, the countdown being
  cancelled by a recovery, the pause (with the condition that tripped it, the tick and heap
  numbers behind the decision, and the percentage it stopped at), and the resume.

### Changed

- **The LOD auto-enable notice was telling operators its cost was zero.** It printed "~5.8 KB/chunk;
  measured cost to pregen speed: none". Measured on one machine, same heap, same radius, virgin
  ground per arm: **108.5 chunks/sec with LOD off against 50.6 with it on**, and about 12 KB/chunk
  of store rather than 5.8. LOD generation roughly halves pre-gen throughput. The notice now says
  so. Nothing about LOD itself changed -- only the claim made about it. This also explains why a
  dedicated server pre-gens slower than a client: LOD auto-enables on a dedicated server and stays
  off on a client.

## [4.3.1] - 2026-09-18

A world-enter pregen that stopped early was recorded as having finished, and the world was then
skipped forever. Reported on mod_support #35: a 5000-block radius produced a partial area, and on
re-entry Chunksmith announced the world was already pre-generated and refused to run again. The
resume-on-re-entry behaviour that makes a large radius workable at all was the exact thing being
destroyed -- a 5000-block radius is about 306,000 chunks, which nobody finishes in one sitting.

### Fixed

- **The world-enter pregen treated "the task ended" as "the work finished".** It recorded completion
  from `GenerationCompleteEvent`, which `GenerationTask` fires from the single end-of-task path that
  a genuine exhaustion of the iterator, a cancel, a pause and an **auto-pause** all reach. The task's
  own comment beside that line already said it: *"Ending a task is not the same as finishing the
  work."* Auto-pause is the likely trigger in the wild -- when the server cannot keep up,
  `GenerationTask` deliberately stops rather than stutter and expects the resume watcher to pick the
  run back up, which is correct behaviour and is not being changed here. What was wrong is that
  stopping made Chunksmith write `worldenter-done.json` with the **configured** radius, describing a
  run that had covered a fraction of it. `WorldEnterDone.satisfies()` then did its job perfectly and
  skipped that world on every subsequent load.
- Completion is now recorded only when the task itself reports the selection covered. The progress
  event already carries that verdict (`GenerationTask.update()` sets `complete` only when
  `chunkIterator.total() - finishedChunks == 0`), so the number being trusted is the task's own
  iterator total rather than this feature's `estimateChunks()` circle-area approximation -- which is
  documented as inexact and has no business deciding whether a permanent record gets written.
- **The world is released either way.** Whatever ended the task, the player is behind a frozen world
  and a progress screen, and leaving them there is the one outcome that is never acceptable. Only the
  permanent record is now conditional.
- **The log stops lying.** A run that ends short says how far it got, that it is deliberately not
  being recorded, that it will resume on the next load, and that an auto-pause above is the usual
  reason. It previously said "world-enter pregen finished; releasing the world. It will not run again
  on this world." on exactly this path, with a `Task stopped` line immediately above it.

### Notes

- **If a world is already stuck, it stays stuck until the record is removed** -- this build cannot
  un-write what a previous one recorded. Delete `<world>/chunksmith/worldenter-done.json`, or raise
  `worldEnterPregenRadius` above the recorded value, and the feature re-arms.
- No change to auto-pause, to the radius, to the shape, or to the selection. The reported symptom of
  a square area is what a partial concentric run looks like: the pattern walks square rings outward
  from the centre, so a run that stops early leaves a filled square well inside the circular
  selection. That part was working as designed and only looked wrong because it had been declared
  finished.

## [4.3.0] - 2026-09-17

The world-enter pregen always centred on (0, 0). Any mod that moves world spawn -- and plenty do --
therefore had it pregenerate the wrong part of the world: the player waits behind a progress screen
while terrain nobody is going to stand on is built, and the terrain around them is generated on foot
afterwards anyway. Reported on mod_support #34.

### Added

- **`worldEnterPregenCenter`** -- where the world-enter pregen is centred. `origin` (the default,
  and what every existing world already did), `spawn` to follow the world's spawn point, or an
  explicit `x,z`. Settable in `config/chunksmith/config.json` or with
  `/cs set worldEnterPregenCenter spawn`.

  In a command the coordinate form needs quotes -- `/cs set worldEnterPregenCenter "512,-64"` --
  because an unquoted command argument cannot contain a comma. `origin` and `spawn` need no quotes,
  and the config file takes the bare form either way. All three were checked on a live server, not
  assumed: the unquoted pair is the one thing that does not parse, and it fails loudly rather than
  storing something nobody asked for.

- **The server now tells you when no client has ever reached the LOD backchannel.** It has always
  logged the port at startup and said to open it; three separate operators have now missed that line
  in a modded server's boot spam and reported the symptom instead. The server can tell the
  difference on its own -- a client is connected, a download credential was issued, and yet nothing
  has served AND nothing has been rejected, which together mean no request ever arrived -- so it
  says so, once, to the operator, at the moment it matters rather than at boot. Throttled to one
  message per player every ten minutes.

  The consequence differs by platform and the message says which applies to you: on the mod the LOD
  falls back to the game connection, so it still arrives, just slowly. **The plugin has no such
  fallback, so an unreachable backchannel there means no LOD at all** -- which makes the plugin the
  side that needed this notice most, and the side that did not have it until now.

  The notice now also names the cause it used to leave out. `lodBackchannelBindAddress` defaults to
  empty, which means "bind wherever the game bound" -- that is, whatever `server-ip=` says in
  server.properties. Unset, which is the normal case, that is every interface and all is well. But a
  hosted panel behind a proxy routinely sets `server-ip=127.0.0.1`, and the backchannel then binds
  loopback only: unreachable however carefully the port is forwarded, and producing exactly the
  signature this notice fires on. It now says so, and gives the override --
  `/cs set lodBackchannelBindAddress 0.0.0.0`.

- **`/cs set` names the accepted forms when it refuses a value.** A rejected setting used to say
  only that the value was invalid, leaving you to guess the shape it wanted.

### Fixed

- **`/cs status` and `/cs progress` could answer with silence while a pregen was running.** Both
  read the list of tasks, then printed only those whose world matched one the server currently
  listed -- and when none matched they printed nothing at all, not even "no tasks", because there
  were tasks. A player watching chunks generate could ask what was running and be told nothing, in
  two different ways. Both now report every task they hold; each line already named its own world,
  so the filtering was never buying anything. Reported on mod_support #33.
- **The world-enter estimate no longer swings by an hour between redraws.** Reported from real play:
  "time remaining" jumping from 1-2 hours down to 30 minutes, several times a second. The estimate
  is measured over a window of eight samples, which was written for samples about a second apart --
  but it is fed `GenerationProgressEvent`, which fires once per finished chunk, throttled to ten a
  second rather than to one. Eight of those is under a second of history, so on a bursty run the
  "rate" was whichever side of a burst it happened to catch. Samples closer together than a second
  are now ignored, so the window really is the few seconds it claims to be.

  Nothing about the window length or the arithmetic was wrong; the samples were simply arriving an
  order of magnitude faster than the code consuming them assumed. A rate is only as meaningful as
  the interval it is measured over.

### Changed

- **Every cell was rebuilt against a current loader and a current fabric-api.** This is not a
  behaviour change; it is a coverage one. The pins had drifted -- NeoForge 26.3 was three betas
  behind, 26.2 four builds, and several pre-26 cells more -- and because the declared ranges are
  deliberately wider than the build pins, nothing was ever broken by it: the jars loaded on the
  newer loaders perfectly well. What had drifted was that the jars players run were not the jars
  that were tested. NeoForge is now 26.1 `26.1.2.109` / 26.2 `26.2.0.88` / 26.3 `26.3.0.4-beta`,
  fabric-api 26.1 `0.155.3` / 26.2 `0.160.0` / 26.3 `0.160.7`, and the pre-26 Forge and NeoForge
  cells are current too.

  **Forge 1.21.11 is the one exception and stays at `61.1.0`:** newer builds on that line cannot be
  built here at all, because ForgeGradle 6 throws `duplicate entry: mcp/client/Start.class` while
  assembling the mapped artifact. The published Forge bundles are not at fault -- they carry no
  duplicate -- and `61.1.0` succeeds only because its artifact was derived months ago and is still
  cached. That jar declares `[61,)` with an open upper bound, so it loads on newer 61.x regardless.

- **The completion record now stores the centre as well as the radius.** It already stored the
  radius so that raising `worldEnterPregenRadius` could re-arm a world that had been finished at a
  smaller one. The centre needs the same treatment for the same reason: without it, changing the
  centre on a world already recorded as done would be silently ignored forever, which is the exact
  failure the stored radius exists to prevent.

## [4.2.0] - 2026-09-16

Minecraft 26.3 shipped stable on 15 September. The 26.3 jar that was live before this release could
not load on it at all -- not degraded, absent -- because every 26.3 pre-release moved the resource
pack format, so that jar was pinned to exactly one build and 26.3 stable was a different one. This
release ends that: 26.3 is a settled line now and takes the same closed range every other 26.X line
has, so one jar serves 26.3 and everything after it up to 26.4.

### Added

- **NeoForge on 26.3.** The first NeoForge build Chunksmith has ever shipped for a 26.3 line --
  NeoForge only published a 26.3 loader (26.3.0.1-beta) this week, which is why the line was
  Fabric-only until now. Requires NeoForge 26.3.0-alpha or newer.

### Changed

- **The Fabric 26.3 jar now declares `>=26.3- <26.4` instead of a single exact build.** It is the
  same range shape 26.1 and 26.2 have carried since they settled. Nothing about the mod changed
  between 26.3-rc-1 and 26.3 stable; the eight files Mojang touched are window handling, the
  multiplayer screen and version stamps.
- **The Bukkit / Paper / Spigot plugin now claims 26.3.** One plugin jar already covered the whole
  26 line; this is the metadata catching up so the 26.3 build is listed for it.

## [4.1.0] - 2026-09-14

Pregen throughput. The default pipeline width was wrong on every machine that was not an 8-core
dedicated server, and on the Bukkit plugin it was wrong everywhere.

### Changed

- **`dispatchMaxConcurrent` now defaults to 200 on every platform, and no longer scales with core
  count.** It used to be `cores * 25`, which reads like protecting a small machine and does the
  opposite. Benched on a 2-core server (625 chunks, every JVM thread pinned): 8 -> 15.6 cps,
  16 -> 17.7, 24 -> 19.5, 50 -> 16.9, 100 -> 21.5, **200 -> 29.8**, 400 -> about 25 and stalling.
  The 8-core bench behind the old default agrees: 50 -> 31.6, 200 -> 43.9, 600 -> 42.4. Two
  machines four core-counts apart, the same knee -- because a chunk request spends almost all of
  its life waiting on vanilla walking it up its statuses, so width buys concurrency against
  latency, and latency does not shrink when you remove cores. On two cores the old formula gave 50
  and cost that machine 43 percent of its throughput.
- **The Paper / Spigot plugin gets the same default for the first time.** `BukkitConfig` carried
  its own hard-coded 50, separate from the mod's, so no plugin server ever saw any dispatch tuning
  -- old or new. Both platforms now read one constant.
- **Single-player gets the same 200 as a dedicated server, and that was measured too.** On a
  4-core client with voxy and Sodium (16640 chunks, interleaved arms), width 200 took 275s and
  298s with a worst pause of 6.0s; width 16 took 458s and 379s with worst pauses of 20.9s and
  16.4s. Narrowing the pipeline costs throughput AND makes the longest stall worse; it does not
  trade one for the other.

### Fixed

- **The dispatch controller converges instead of oscillating.** It backed off one slot at a time
  and then climbed all the way back to the ceiling, so a machine that could not sustain the
  ceiling re-entered overload every time it recovered -- generate, pause, generate. A sustained
  overload now halves the width instead of stepping, and the controller remembers the widest
  setting that ran healthily and will not burst past it. Reported on mod_support #20 and #33.

### Added

- **`/cs debug` reports the dispatch pipeline**, and `/cs diag` is a new alias for it. The width
  the controller settled on only ever appeared in a throttle notice and the threshold it steers
  against appeared nowhere, so "the pregen keeps pausing" could not be answered by looking.
  Requested on mod_support #32.

### Changed (diagnostics)

- **`/csclient status` no longer describes multiplayer when there is no server.** Transport,
  token, injected, download and the store counters are the multiplayer client path and are inert
  on an integrated server; printed unconditionally they read as a broken feature. It now leads
  with the mode and omits what does not apply.


## [4.0.0] - 2026-09-13

Breaking. The command surface is reorganised by who can run a command and where it executes, and
`/cslod` is retired. Protocol version moves to 4.

### Changed

- **Commands are split by audience, not by feature.** `/cslod` grouped things by subsystem, which put
  three client-side operations behind a server permission gate and gave the client's own state no
  readout at all. Server operator commands now live under the existing `/cs` root, which already
  carries the permission gate; everything a player runs for their own client lives under a new
  `/csclient`.

  | was | now |
  |---|---|
  | `/cslod status` | `/cs lod status` |
  | `/cslod token <player>` | `/cs lod token <player>` |
  | `/cslod set` | `/csclient set` |
  | `/cslod inject` | `/csclient inject_voxy` |
  | `/cslod dhpush` | `/csclient inject_dh` |

- **`/csclient` is a real client command**, registered through Fabric's
  `ClientCommandRegistrationCallback` and NeoForge/Forge's `RegisterClientCommandsEvent`. It therefore
  works when connected to a server that has never heard of Chunksmith, which is exactly when you want
  to ask why no LODs are arriving. It does not exist on the Bukkit plugin; there is no client there.
- **`inject` and `dhpush` became `inject_voxy` and `inject_dh`.** One was named for its verb and the
  other for its target, so neither said what it did.
- **Both status commands print one value per line** instead of a single packed line.
- The per-subcommand operator gates are gone. `/cs` gates at its root, and `/csclient` needs no gate.

- **The client store is keyed to the WORLD, not the server address.** A client used to file LOD under
  the host it connected to, so a world that changed address looked brand new and was downloaded again,
  while two unrelated worlds behind one address shared a store and overwrote each other. The server now
  mints a stable id per world and the client files under that. Stores from before 4.0 are left alone,
  listed by `/csclient status` as `pre-4.0 stores`, and cleared by `/csclient reset` when you want the
  space back. Against a 3.x server the client falls back to the old host key, because that server has
  no id to give.

### Added

- **`/csclient reset`** returns the client to the state it was in before it first connected: the store
  for that server is deleted across every dimension, the injected-region bookkeeping is cleared, and
  the handshake runs again, all without a relog. Until now the only way out of a bad client store was
  to disconnect and delete the directory by hand.

  It cannot give you a clean slate on its own, and says so when it runs. Distant Horizons and Voxy keep
  their own databases, which Chunksmith does not touch by design, so a world that was regenerated
  server-side may still render its old terrain out of the renderer's copy.

- **`/csclient status`** reports the client store: which server it is keyed to, the path, per-dimension
  region counts, transport, renderers, injection progress, and the settings in force. It also reports
  the **renderer queue depth** -- the number `throttleLodDrainTo` below is measured against. Without it
  there was no way to tell whether that setting could ever engage on your machine.

- **`max-disk-mb`** (client) caps what Chunksmith keeps on disk for a world, in megabytes. **Default 0,
  meaning no cap**, which is the behaviour every earlier release had: how much a client wrote was
  decided entirely by the server's index budget, a number the client cannot see and was never told.
  Nearest terrain is kept first.

  Declining regions does not put the client into a permanent re-download loop. The summary the two
  sides compare is an XOR aggregate, which is its own inverse, so declined regions fold back out of
  the server's number exactly and a capped client settles at "I have everything I intend to have".

- **`throttleLodDrainTo`** (server) makes the LOD governor a barrier: stop dispatching entirely and let
  the renderer drain to that depth before resuming, rather than merely slowing down. **Default 0,
  meaning off, and it should stay off unless you have measured your own machine.**

  It is off by default because the measurement argues against it. On a four-core client with voxy the
  barrier ran about 11% SLOWER than the existing governor and did not change how often the run paused.
  It is here because alternating should beat competing on a machine with no cores to spare -- but that
  has not been demonstrated, and guessing the threshold is how a throttle ends up tuned for one box.

### Removed

- **`/cslod` is gone**, and a 4.x client does not register it under any name. See Compatibility.
- The `SETTING_LIST` / `SETTING_SHOW` / `SETTING_SET` relay. A client command reads and writes
  `config/chunksmith-lod.properties` directly, so the server no longer has to ask the client on the
  player's behalf.

### Plugin (Paper / Spigot)

- **`/cs lod status` and `/cs lod token <player>` work on the plugin too.** Status is reported per
  WORLD rather than per dimension, because that is the shape a Bukkit server actually has: the mod
  keeps one save folder with its dimensions nested inside, Bukkit gives each world its own folder and
  therefore its own store. It answers from the console for the same reason.
- There is no `/csclient` on the plugin and there will not be. That command runs on a client, and a
  Bukkit server does not have one.
- The plugin serves the new world id, anchored to the primary world -- the one `level-name` names and
  the one the others are derived from, so it is the folder whose replacement really does mean "this is
  a different world now".

- **Folia is no longer declared supported.** `folia-supported` is gone from `plugin.yml`, so Folia
  will refuse to load the plugin rather than running it untested. This was announced in 3.3.0 and a
  major release is where it lands. Nothing changes for Paper or Spigot.

  The reasoning is not that Folia is broken -- it is that the Folia harness could not be kept working,
  and a platform nobody tests is an unverifiable claim, which is worse than an absent one. The
  region-scheduler code paths and the `folia-api` compile dependency are still in the tree and come out
  separately; removing them means moving three cells onto `paper-api` and unwinding the JVM-version
  workarounds `folia-api` forces, which is its own change and does not belong in this one.

### Compatibility

`CsLodProtocol.VERSION` goes from 2 to **4**, matching the major version from here on. There was never
a protocol 3.

**4.0.0 is a coordinated upgrade: move the server and the client together.** The two protocols do not
interoperate, so a mixed 3.x/4.x pair turns LOD off in BOTH directions -- the client will not fetch and
the server will not serve. Everything else in Chunksmith keeps working; what stops arriving is the
distant terrain.

This is worth saying plainly because a launcher will offer 4.0.0 to anyone running 3.x, so a client can
be updated into the mismatch without the server being touched by anyone. A 4.x client that lands on a
3.x server now says so in chat on join, rather than leaving you to work out why the horizon went empty.

- **4.x server, 4.x client.** `/cslod` does not exist on either side.
- **3.x server, 4.x client.** The client registers no `/cslod`, so the server's own still arrives in the
  command tree and `/cslod set` still reaches this client's settings. LOD data does not transfer.
- **4.x server, 3.x client.** `/cslod` answers "update your cs client" and does nothing else.

All of that lives in one `legacy` package and comes out in 5.x.


## [3.18.2] - 2026-09-10

### Changed

- **The 26.3 target moves from `26.3-pre-3` to `26.3-rc-1`.** This is the whole release. The 26.3
  pin is exclusive by construction -- one `pack_format` per jar -- so on rc-1 the `3.18.1+26.3` jar
  does not load at all, and "does not load" is the state every 26.3 pre-release leaves the previous
  build in. `pack_format` is UNCHANGED at **97** (rc-1's own `version.json` still reads resource
  97.1 / data 121.0, the first 26.3 build in a while not to move it), fabric-api goes to
  `0.160.3+26.3`, and the dependency predicate is `26.3-rc.1`.
- **No code change was needed.** The pre-3 to rc-1 source diff is 14 text files with nothing added,
  removed or binary-changed, and Chunksmith names none of the six symbols it touches. The one that
  came closest is `ChunkMap`: rc-1 widened its chunk-load-failure branch to report and substitute an
  empty chunk for EVERY non-`Error` cause, where before only `IOException` and `NbtException` took
  that path. Chunksmith's `ChunkMapMixin` is accessors plus an `@Invoker` on `tick`
  (`visibleChunkMap`, `toDrop`, `unloadQueue`, `pendingUnloads`, `getMainThreadExecutor`), none of
  which that branch touches.

### Notes

- **Two rc-1 behaviours change how a pregen run should be READ, not how it runs.**
  `SharedConstants.CRASH_EAGERLY` flips to `false` and `BlockableEventLoop` now rethrows only what
  `isNonRecoverable` admits, so an exception thrown from a task on the main loop LOGS under the
  FATAL marker and the server keeps going. A run that would have crashed on a pre-release comes back
  green on rc-1: grep the log, do not trust the exit code. Separately, that widened `ChunkMap`
  branch means a chunk that fails to load now yields an EMPTY chunk plus a report instead of
  throwing, so a bad chunk can be COUNTED as generated rather than surfacing. Neither is a
  Chunksmith change; both are worth knowing before reading a benchmark off this build.
- **fabric-api must be `0.160.3+26.3` or newer on rc-1.** Earlier builds on the line install and
  then crash the client: every 26.3 fabric-api declares `depends.minecraft = "~26.3-"`, which cannot
  tell one prerelease from another, while `fabric-renderer-api-v1`'s `LevelExtractorMixin` wraps
  `lambda$getViewBlockingState$1` -- a lambda rc-1 deleted when it rewrote `getViewBlockingState`.
  Match the Modrinth `game_versions` label to the exact build. The dedicated server boots clean on
  the wrong API because that mixin is client-only.

## [3.18.1] - 2026-09-08

### Changed

- **An LOD renderer on a DEDICATED SERVER is now reported as an ERROR, in red, instead of a
  warning.** Distant Horizons, Voxy and the neo-voxy fork all count. Nothing else changed about it:
  Chunksmith starts and runs normally, nothing is refused, and no `breaks` is declared. A renderer is
  a client mod -- Chunksmith builds LOD while it pregenerates and serves it to each player's client,
  which injects it into the renderer THEY have installed -- so one on the server generates a second
  copy of terrain this server is already generating.

  The message was already there and was a single grey `WARN` line, which is exactly how it was
  missed by the operator it was written for (mod_support #27: nothing was wrong with the mod, and
  removing Distant Horizons from the server was the entire fix). It is now a red block that says
  what to do, when keeping it is nevertheless correct, and -- because red looks like a crash -- that
  Chunksmith itself is fine.

  The reasoning is per-renderer, because the reasons differ. Distant Horizons has a server half that
  can legitimately serve vanilla DH clients, so the banner names that as the one case for keeping
  it, and only a DH report mentions the `/cslod dhpush` console spam. Voxy and neo-voxy have no
  server half at all, so they get no such carve-out.

  Single-player is untouched. An integrated server runs inside a client that needs its renderer, and
  telling that player to remove it would be wrong.

- **Renderers are called what their authors call them.** Every operator-facing line now says
  "Distant Horizons", "Voxy" and "neo-voxy" rather than the raw mod ids `distanthorizons`, `voxy`
  and `neovoxy`. Detection is still by id -- that is the only name a loader has -- but nobody
  installed a mod called `distanthorizons`. This also settles a smaller drift: the startup error and
  the LOD auto-enable notice were reading from two different renderer lists, one of which had never
  heard of the neo-voxy fork, and printed their two vocabularies two lines apart in the same log.
  Both now read from one place.

## [3.18.0] - 2026-09-04

### Added

- **World-enter pre-generation comes to Minecraft 1.20 through 1.21.11.** The feature that shipped in
  3.17.0 for 26.x only -- your single-player world pre-generates itself behind a progress screen
  before you start playing it, and the world (you included) is held still while it runs -- now works
  all the way down to 1.20. Same settings, same behaviour: `worldEnterPregen` to turn it off,
  `worldEnterPregenRadius` to size it.

  Covered: **every 1.21 release, 1.21 through 1.21.11**, and **1.20 through 1.20.6**, on Fabric,
  NeoForge and Forge wherever each loader exists there. The gaps are the loaders' own, not the
  feature's -- Forge never shipped a 1.21.2 or 1.20.3 build, and Forge 1.21.9 is unsupported
  everywhere.

  **Below 1.20.5, Chunksmith supplies the freeze itself.** Minecraft gained a tick freeze in 1.20.3;
  before that there was nothing to borrow. Rather than leave those versions out, Chunksmith re-adds
  the same guards Minecraft's own freeze uses, so the world is held exactly as it is everywhere else
  -- and pre-generation keeps running behind the screen, which is the whole point.

  Otherwise very little changed to get here. The tick freeze is identical from 1.20.3 to the current
  snapshots, so holding the world needed no per-version work at all. What genuinely differs is small:
  26.1 renamed the screen's render entry point and its centred-text call, 1.21.11 moved the
  time-advance game rule to a new package and changed how it is both read and written, and older
  Forge builds report a client tick differently. Those are the seams; the rest is one shared source.

## [3.17.2] - 2026-09-04

### Changed

- **The 26.3 build now targets `26.3-pre-2`.** Chunksmith pins its 26.3 jar to one exact
  Minecraft build rather than a range, because `pack_format` has moved on nearly every 26.3
  build and a jar carries exactly one. 26.3-pre-2 shipped the same day this release was
  prepared, so the jar targets it rather than going out already a build behind. `pack_format`
  is unchanged at 97 -- read from 26.3-pre-2's own `version.json`, not assumed.

  Nothing else differs between the two builds for this mod: the only Minecraft change on a
  surface Chunksmith attaches to was `ServerChunkCache.tickChunks` losing a parameter, and
  Chunksmith does not hook that method.

### Fixed

- **The world no longer runs on underneath the "Preparing your world" screen.** The progress screen
  drew a panel in the middle and left the live world rendering behind it at full brightness, so you
  could watch yourself standing there -- and, if the spawn was not flat ground, watch yourself fall.
  It reads as though the freeze is not working. It was: Minecraft's tick freeze deliberately exempts
  players, so everything else really was held while the player alone kept moving. The screen is a
  full backdrop now, and there is nothing to misread. (mod_support #20, reported by Maker261)

- **You are no longer the only thing still ticking while your world pre-generates.** Because of that
  same exemption, the player kept running for the whole freeze -- which is 80 minutes or more at the
  default radius. Hunger drained, fall damage applied, and a spawn over water could drown you while
  you watched a progress bar. The player is now frozen along with everything else until the run
  finishes or you press **Enter World Now**, and is released with the rest of the world.

## [3.17.0] - 2026-09-02

### Added

- **Your world can pre-generate itself before you start playing it.** On a single-player world,
  Chunksmith now freezes the world on entry and pre-generates a 4096-block radius behind a progress
  screen, with a filling bar, a live estimate of the time remaining, and an **Enter World Now**
  button. Pressing it hands the world straight back to you -- it does **not** stop the run.
  Generation carries on in the background and yields to you from then on.

  Freezing does **not** make generation faster. It stops the world moving while it runs, so nothing
  ages, wanders off or starves while you wait.

  **Once a world has finished, it never does this again.** A completed run is recorded, so loading
  that world afterwards goes straight in. Leaving early with the button records nothing, so the next
  load simply continues where it stopped, and raising `worldEnterPregenRadius` asks for more world
  and starts it again.

  It works in a world created without cheats -- the settings are changed directly rather than through
  the command interpreter -- and everything it borrows is written down before it is touched, so a
  crash mid-freeze is put back on the next start rather than leaving your world frozen.

  On by default, MC 26+ on Fabric and NeoForge, single-player only. Turn it off with
  `worldEnterPregen`, or size it with `worldEnterPregenRadius` (default 4096).
  (mod_support #20)

### Fixed

- **An IPv6 address can now actually be set with `/cs set`.** Quoting it -- the obvious thing to
  try once the bare form is refused by Minecraft's command parser -- used to fail too: the quotes
  were arriving as part of the value, so `"2001:db8::1"` was rejected as malformed. Both routes
  were closed on a setting whose whole job is naming an address. Quoted values now work
  everywhere, on every loader and the plugin. (Bare IPv6 still cannot work -- Minecraft's parser
  stops at the first colon -- so quote it: `/cs set lodBackchannelHost "2001:db8::1"`.)

- **Impossible addresses are refused instead of stored.** `256.1.1.1` was accepted and kept: four
  numeric labels satisfy every ordinary hostname rule, so the setting held an address that could
  never resolve and the only symptom was a backchannel that quietly did not work. Also refused
  now: `1.1.1.999`, `1.2.3`, `1.2.3.4.5`, `010.1.1.1` (a leading zero means octal to some
  resolvers and decimal to others) and `example.123`. Fully-qualified names ending in a dot, like
  `example.com.`, are accepted -- they were being refused.

- **`0.0.0.0` is no longer accepted as the address to advertise to clients.** It is exactly right
  for `lodBackchannelBindAddress` (listen on every interface) and meaningless for
  `lodBackchannelHost`: a client told to connect to `0.0.0.0` has been told nothing. Leave that
  key empty if you want each client to use the address it connected on.

- **A server whose hostname contains an underscore can now serve LOD over the backchannel.**
  `myserver_minecraft.example.com` broke it in two places at once: the address was rejected outright
  by the config, so `lodBackchannelHost` silently reset to empty and could not be set at all; and the
  download itself failed on every region without ever falling back to the slower in-band channel, so
  it looked like the mod had simply stopped. Both are fixed -- such a host is now accepted, and the
  downloader resolves it and reports plainly in the log what it did. If a host genuinely cannot be
  reached, it now says so and falls back instead of going quiet.
  (mod_support #26, reported by arsenelupin0)

### Removed

- The standalone Chunksmith-Client mod is gone -- the project has been retired and its repository
  deleted -- so everything that referenced it has come out: the `chunksmithclient` incompatibility
  declarations from the Fabric and NeoForge manifests, and the startup check that warned when both
  were installed.

  **If you still have an old Chunksmith-Client jar installed, remove it.** Chunksmith no longer
  refuses to start alongside it; both mods register the same `chunksmith:lod` channel, so having both
  is now a duplicate registration rather than a clear error message. Its multiplayer LOD job has been
  built into Chunksmith itself since 3.1.0 -- you lose nothing by deleting it.

## [3.16.0] - 2026-09-02

### Changed

- The 2 GB ceiling on a LOD index answer is a setting now, instead of a number compiled into the
  jar. A server answers "here is what is in range" by listing regions nearest-first until it has
  named two gigabytes of them, and then stops. **That default has not changed, so upgrading changes
  no server's behaviour.** What changed is that you can raise it, and that the log now tells you it
  happened and why (mod_support #23).

  Why it matters: the budget does not scale with how far a client says it can draw, so it binds at
  the same distance on every answer. At a Distant Horizons radius of 8192, roughly 800 regions are
  in range at about 5 MB each -- a little over 4 GB -- and 2 GB allows about 395 of them. Terrain
  past that ring never arrives at all for a player standing still. At radius 4096 the same world
  needs about 1.5 GB and never reaches the ceiling, which is why this only ever looks like a problem
  at large radii.

  **If your players run large render distances, raise `lodIndexBudgetMb` or set it to 0.** 2048 is a
  bandwidth default, not a safety limit -- nothing downstream requires it. The index message has its
  own region cap, the backchannel serves over HTTP at the client's pace, and the in-band path drips
  fixed 24 KB slices four to a tick rather than sending a total.

- The "capped at N of M regions" warning stopped promising that travelling would fix it. It only
  appears now when the region cap actually binds, it says whether moving will help, and it is
  logged once per player per ten minutes instead of once per scan.

### Added

- `lodBackchannelBindAddress` (`lod-backchannel-bind-address`) and `lodBackchannelHost`
  (`lod-backchannel-host`): the backchannel's address is settable now, not only its port
  (mod_support #24).

  Two keys, because they answer two different questions. The bind address is where the socket
  LISTENS, and it exists because the backchannel followed whatever the game bound: a host that sets
  `server-ip` to `127.0.0.1`, which is normal behind a proxy, got a backchannel on loopback that no
  player could reach, and the only symptom was every client quietly falling back to the slow in-band
  channel while the log said `listening on /127.0.0.1:25566`. Set `0.0.0.0` to listen everywhere
  regardless.

  Binding everywhere does not finish the job, though, which is why there is a second key. The client
  has always worked out where to fetch from by reusing the address it connected to, and that is a
  better answer than anything the server can guess -- it is an address that demonstrably reaches
  this server from where that player is sitting. It is wrong in one shape: the backchannel reachable
  at a different address from the game port. `lodBackchannelHost` is how a server says so.

  Both rebind and re-advertise on the spot, the way `lodBackchannelPort` does. An address key that
  waited for a restart would be no use to the operator it is for. Set either to `none` to clear it.

  No protocol version change, and no upgrade order to worry about. The host rides after the last
  field a 3.15.0 client reads, so an old client never sees it, and a 3.16.0 client talking to an old
  server just finds nothing there and carries on using the connect address.

- `lodIndexBudgetMb` (`lod-index-budget-mb` in the plugin's `config.yml`): the ceiling in megabytes
  on how much LOD one answer may offer a client. **Default `2048`**, which is exactly what the old
  hard-coded constant was, so nothing moves on upgrade. `0` means no limit. Settable live with
  `/cs set lodIndexBudgetMb`. See the note above on when to raise it -- roughly, a Distant Horizons
  radius of 4096 fits inside 2 GB and a radius of 8192 does not.

### Note

- The budget is what limits a client's LOD download, and there is deliberately no client-side disk
  limit: the server admin sets the ceiling, and 2048 MB per dimension is what a client accumulates
  by default. Raising `lodIndexBudgetMb` raises that too -- a server set to `0` hands a radius-8192
  client roughly 4 GB per dimension. Worth knowing before setting it.

## [3.15.0] - 2026-08-26

### Added

- The Bukkit/Paper plugin can send LOD to players now. Until today it generated the data and had no
  way to deliver it, so anyone running the plugin got a store on disk and players who saw nothing --
  and no combination of client mods could change that (mod_support #18).

  Every piece of the machinery had been shipping inside the plugin jar since 3.2.0, because it lives
  in the shared code. Wire format, token store, HTTP backchannel: all present, all unreachable,
  because nothing registered a channel or started the server. This release is the wiring.

  Nothing to configure. If LOD is on, the plugin registers the channel, opens the backchannel port
  and answers clients the way the mod does. `lod-backchannel-port` in `config.yml` works as it does
  on the mod, and the startup line tells you which port your players need to reach.

  One limitation. The mod falls back to streaming LOD down the game connection when the backchannel
  port is unreachable; the plugin does not do that yet, so a blocked port means players get nothing
  rather than something slow. The log says so instead of going quiet. Open the port, or set one your
  host allows.

- A client on a Paper server actually receives LOD. The first cut of the above answered the
  client's hello and stopped there, which looks exactly like working: the server logs the greeting,
  opens the port, mints a download credential, and serves nothing at all, because the client is
  waiting on a region index that never comes. Two things were missing.

  Index and sync requests are answered now. The hello is only the introduction -- the client then
  asks what is near it, compares that against what it already has, and downloads the difference, and
  it asks again every few minutes as it travels. Both are answered off the main thread, filtered to
  the draw distance the client reported.

  And Bukkit is told to accept the reply. A Bukkit server only delivers a plugin message on a
  channel the client announced with `minecraft:register`, and drops everything else without a word:
  no exception, no log line, no packet. A modern Fabric client never makes that announcement, so the
  server could hear the client perfectly while the client heard nothing back. The plugin now
  registers the channel for a player who has already spoken to it on that channel, which is proof
  enough that they speak it.

  Measured on Paper 26.2 with a Fabric client and voxy: 16 regions, 27 MB, 5928 chunks handed to
  the renderer. The symptom this replaces was `0 files, 0 bytes` with a live token beside it.

### Changed

- The plugin's startup message no longer says it cannot serve LOD, because it can.

- One region scan now, shared by every platform (`CsLodIndexScan`). "Which regions can this
  player see?" has to give the same answer on a Fabric server and a Paper server, and a second
  copy of that rule would have drifted with nothing to catch it -- the symptom being a client that
  fetches the wrong regions on one platform only. The loaders and the plugin call the same code, and
  sixteen tests pin the range, settle, ordering and cap behaviour.


## [3.14.0] - 2026-08-26

### Added

- `lodBackchannelPort` -- the LOD backchannel port is yours to choose. It was derived from the game
  port and nothing else, always `serverPort + 1`, with no way to change it. Fine on a box you own,
  impossible on a managed host that will not hand you the port next door (mod_support #19). The new
  key takes an explicit port. `0` keeps the old derived behaviour and remains the default, so an
  existing server is unaffected and nothing needs to be set.

- `/cs set lodBackchannelPort <0|1024-65535>`, and it takes effect immediately. No restart. The
  backchannel stops, rebinds on the new port, and every connected client is told the new port and
  handed a fresh download credential in the same pass. Clients never had a port setting to begin
  with -- the server has always advertised it on connect -- so changing it costs a player nothing.

- `/cs status`. Pre-gen state and the LOD backchannel in one place, because those are the two
  questions operators actually arrive with: "is it generating?" and "why are my players getting no
  LOD?". The second answer previously lived in `/cslod status`, which does not appear in `/cs help`,
  so it was effectively hidden from the people who needed it.

### Fixed

- Setting the backchannel to the game's own port silently disabled it, and stuck. The bind refused
  the port -- correctly, and said so -- but the value had already been written to the config and the
  command answered "lodBackchannelPort is now 25565". So: an operator told the setting had worked, a
  backchannel that was off, and a config that kept it off through every restart until somebody
  thought to look. Refused now at the moment it is typed, nothing is saved, and the command says it
  was rejected.

- A paused single-player pre-gen made no progress at all, and said nothing about it. Since 3.3.0.
  Pausing is how people run a big pre-gen -- the menu is open, nothing else is competing, the
  generator has the machine -- so this took the mod's best case and turned it into its worst one,
  with no error to explain it (mod_support #17).

  3.3.0 introduced a ticket safe point: all chunk-ticket work goes onto a queue that is drained
  once per tick from `MinecraftServer.tickServer`. That fixed a real crash, and on a dedicated
  server it fires every tick without exception. But `IntegratedServer.tickServer` calls
  `tickPaused()` and returns without calling its superclass whenever the game is paused, so on
  single-player the drain simply never ran. Ticket work piled up, no chunk was ever given a ticket,
  and the generator, which runs on its own thread, kept looping happily over work the server would
  never accept. Nothing threw, so nothing was logged.

  The paused tick now drains the queue before it runs housekeeping. Safe precisely because the
  server is paused: the safe point exists to keep ticket changes out of the chunk-tick walk, and
  that walk does not happen while paused.

- Resuming a pre-gen over ground you already generated is much faster. Chunksmith keeps an
  in-memory map of what it has generated, but that map starts empty every time the game starts -- so
  on the run where it matters most, re-running a selection after a restart, it knew nothing and
  asked the chunk system about every single chunk, one asynchronous round-trip at a time, purely to
  be told the chunk was already there. A region file's header describes 1024 chunks at once, so that
  question is now answered by reading a handful of files before the run begins: 5929 existing chunks
  identified in 183 ms where the old path spent about seven seconds, and 14898 in 301 ms. The saving
  scales with the selection, so a large resumed pre-gen that used to spend minutes deciding it had
  nothing to do now starts almost immediately.

  Only chunks recorded as fully generated count; anything else is generated as normal. If a region
  file cannot be read, those chunks are checked the old way.

### Changed

- The progress line no longer makes a healthy run look like a failing one. Resuming a pre-gen
  reported a rate in the thousands of chunks per second that then fell steadily to a few dozen, and
  an ETA that grew to match. Nothing was slowing down: already-generated chunks counted toward the
  percentage but not toward the rate, so the figure started from a number that meant nothing and
  spent the next minute converging on the truth. Watching it, the only reasonable conclusion was
  that the mod was grinding to a halt -- which is what somebody reported (mod_support #17).

  The rate is now averaged over at least five seconds, so it climbs to the real figure instead of
  falling from an imaginary one, and the progress line says how many chunks were already there
  versus how many this run actually generated:

      Task finished for minecraft:overworld. Processed: 5929 chunks (100.00%),
      Total time: 0:00:00 -- 5929 already generated (skipped), 0 newly generated

- A backchannel that cannot bind says so at WARN now, naming the port. It was logged at INFO,
  worded as though nothing much had happened, and the mod quietly fell back to the slower in-band
  channel. That is the line an operator needed to see and did not: "Chunksmith is installed on both
  sides and no LOD ever arrives" reads like a broken mod, not like a closed port. The message names
  the port that failed and says what to do about it.

- The Bukkit/Paper plugin says plainly that it cannot send LOD to players. It writes a CSLOD store
  and has no channel to serve it -- by design, and always true -- but the startup line said "no
  renderer feed on this platform yet", which an operator reads as a remark about the server rather
  than as "your players will receive nothing". Somebody ran Chunksmith on their server and their
  client, got no LOD, and had to open an issue to find out that no combination of mods could have
  worked (mod_support #18). The message now names the consequence, names the build that does support
  it, and says outright that no client mod is a workaround. The store is still written and still
  worth having: it becomes servable the moment that server moves to the mod build.

## [3.13.0] - 2026-08-21

The first release since 3.4.1. Versions 3.5.0 through 3.12.0 were built and tested in-house but
never published, so everything they contain arrives here and this entry covers the whole line. A
pre-gen could hold the entire world open until the server died; that is fixed. Throughput on a
multi-core server is up substantially. And the mod now tells you what it is doing instead of leaving
you to infer it from tick times.

### Fixed

- A pre-gen could hold the entire world open, and the server would die to the tick watchdog. The
  headline fix. A held chunk does not cost one chunk: its ticket sits at FULL level and vanilla's
  distance manager propagates that level outward one ring at a time, so a single held ticket keeps a
  whole neighbourhood resident. Measured on a live 1.21.11 server, 20 held tickets held 3,507
  resident chunks -- roughly 25 resident chunks per held ticket at pre-gen clustering. 3.4.1 had no
  cap on the settle frontier at all, which is how a real server reached 75,045 resident chunks,
  pinned its heap at 107% of an 8 GB `-Xmx`, and collapsed to 5 chunks per second with a 42-hour
  ETA. The frontier is now bounded by `pregenSettleMaxHeld` (default 256), and memory is bounded
  directly by `throttleMaxHeapPercent` rather than by any proxy.

- The unload backlog outlived the task that created it. Housekeeping was armed by a running task,
  so when a run paused or finished, whatever backlog remained was handed to vanilla's budgeted pass
  -- which does almost nothing once the tick is already over budget, and the tick was over budget
  precisely because of the retained chunks. The backlog was then permanent until a restart.
  Housekeeping is now armed while a BACKLOG exists, not while a task exists.

- Three separate mechanisms were suppressing their own recovery. Releases are driven by new chunks
  arriving, so gating dispatch also stopped the releases that would have opened the gate; a gate
  holding dispatch was given the small unload budget, so nothing unloaded and it never reopened; and
  the settle frontier froze at its cap during a hold while holding the very tickets that blocked
  recovery. All three now release, drain and re-arm from the tick instead.

- `/cs debug` answered "An unexpected error occurred trying to execute that command". The residency
  snapshot contained a literal percent sign and the message path runs through `String.format`.

- `/cs continue` reported "Task already started!" while the previous run was still draining,
  leaving the operator with a stopped pre-gen and a message saying the opposite. It now says what is
  actually happening.

- The ticket diagnostics were compiled into the shared mixin but written against 1.21.11-and-newer
  shapes, so this whole line of work could only build for 1.21.11. They are now gated on the
  presence of those shapes and every supported version has a jar again.

- A 26-line drift: `ChunkPos` became a record and lost its packed-long constructor.

- Config range-clamp warnings went nowhere. `GsonConfig` and `TaskScheduler` logged through
  `java.util.logging`, which no loader routes into the game log, so a clamped value was silently
  corrected with the explanation discarded. Both now use slf4j like the rest of the mod.

### Added

- `dispatchMaxConcurrent` -- how many chunk requests stay in flight. The single biggest throughput
  lever in the mod, and it was previously fixed at 50 and reachable only through an undocumented
  `chunksmith.maxWorkingCount` system property. Nothing was saturated at that cap: CPU sat at 255 of
  800 percent, workers at ~24 percent, the server thread at ~10. Measured on an 8-core dedicated
  server: 50 -> 31.6 chunks/sec, 200 -> 43.9, 600 -> 42.4. So 200 is the knee, worth +39 percent,
  and beyond it the remaining ceiling is vanilla promoting about 2.2 chunks per tick at 20 tps. The
  default now scales with the machine -- `min(400, max(50, cores * 25))` -- with a floor of 50 so no
  server gets slower than it was. Live-settable with `/cs set`.

- A pre-gen now pauses when the server cannot sustain it, and resumes when it can.
  `autoPauseOnOverload` (default true) and `autoPauseGraceSeconds` (default 120). A gated run on an
  overloaded server does not stop, it stutters -- measured at 60 chunks in two minutes, which is
  indistinguishable from a hang, keeps the server under load throughout, and produces nothing. Both
  directions require the condition to hold continuously for the grace period. A human `/cs pause`
  outranks it in both directions and is never auto-resumed.

- `throttleMaxHeapPercent` (default 85) bounds the run by measuring memory. Three earlier releases
  tried to bound a pre-gen with a proxy -- queued writes, LOD queue depth, resident chunks, chunks
  added since the run started -- and each was wrong on a live server in a different way. A chunk is
  worth wildly different amounts of heap depending on what came with it, so no chunk count means the
  same thing on two worlds.

- The mod now reports what it is doing. `/cs debug` prints a chunk-residency snapshot, a ticket
  ledger, and an unload breakdown with a plain-English verdict; a drain logs one line when it starts
  and one when it ends, naming the outcome and how many chunks it freed, at WARNING level when
  chunks are left behind. Previously the only way to read residency at all was to set a low cap,
  start a run, and read the backpressure line -- which perturbs the thing being measured.

### Changed

- `throttleMaxAddedChunks` now defaults to 0 (off). On a live server it closed at 22,000 chunks
  with the heap at 40 percent and stuttered a healthy run down to 60 chunks per two minutes. A
  pre-gen's resident set is its FULL chunks plus the mandatory worldgen context ring around each of
  them, and that frontier's perimeter legitimately grows with the radius. It remains available as an
  expert knob.

- The tick-budget baseline now requires 15 consecutive idle ticks, and probes every 60 seconds
  instead of 120. A one- or two-tick gap between chunks is not idle -- it is still paying for the
  chunk that just landed -- and sampling those taught the baseline the mod's own aftermath, observed
  as a baseline reading 49ms and then 116.8ms with no change in load.

- The LOD startup message no longer claims LOD generation costs ~16 percent of pre-gen speed. It
  does not: measured over matched windows, 36.1 chunks/sec with LOD on against 34.2 with it off. The
  message reports the measured cost as none.

- The README documents nine config keys that previously had no documentation anywhere.

### Removed

- The stale-ticket purge is gone, along with its `purgeStaleVanillaTickets` and
  `staleTicketThreshold` keys. A controlled A/B put residency at 16,800 with it on and 16,820 with
  it off -- a 0.1 percent difference -- while it evicted 10,765 tickets. It recovered nothing.

## [3.7.1] - 2026-08-20

### Fixed

- Auto-pause could not see the situation it exists for. 3.7.0 triggered only when one of
  Chunksmith's own throttle gates was holding dispatch. On a live server with the chunk gate off
  (its default) and the heap below its threshold, nothing of ours ever closed while the server
  logged twelve "Can't keep up" warnings and generation fell to 5 chunks per second -- and
  auto-pause sat idle through all of it.

  The condition is now "the server cannot sustain this run", which is either of our gates holding or
  the tick running past twice the target the throttle steers to. Load that has nothing to do with
  Chunksmith still means a pre-gen should not be adding to it. Twice the target is well clear of a
  healthy pre-gen and well short of a server that is merely busy.

## [3.7.0] - 2026-08-20

### Added

- A pre-gen now stops when the server cannot sustain it, and starts again when it can. On an
  overloaded server a gated run does not stop -- it stutters, because the never-wedge valve lets
  through about a second of work every grace period. Measured on a live server: 60 chunks in two
  minutes. That is indistinguishable from a hang to anyone watching, it keeps the server under load
  throughout, and it produces nothing. Chunksmith now pauses, says why, and resumes by itself once
  the server has been healthy for the grace period.

  `autoPauseOnOverload` (default true) and `autoPauseGraceSeconds` (default 120, range 10-3600),
  both settable from `/cs set` and both editable in the config, live. Turn it off and a run pushes
  on regardless.

  Both directions require the condition to hold CONTINUOUSLY for the grace period, and any moment to
  the contrary resets the clock: pausing on the first bad second would stop a run for a passing
  autosave, and resuming on the first good second would restart it into the same wall. "Healthy"
  means the tick keeping up AND the heap having real headroom, because either alone recovers before
  the other.

  A human `/cs pause` outranks it in both directions. It is never auto-resumed, and it clears any
  outstanding auto-pause so a later recovery cannot restart a run somebody deliberately stopped.

## [3.6.1] - 2026-08-20

### Fixed

- The diagnostic's own level thresholds were hand-written and wrong. It classified a chunk as
  droppable at level 44, but `ChunkLevel.MAX_LEVEL` is `33 + RADIUS_AROUND_FULL_CHUNK` -- 41 on this
  version -- so two whole levels of genuinely-droppable chunks were being reported as loaded, and
  the "droppable" figure it printed was noise. It now reads `ChunkLevel.byStatus(FULL)` and
  `ChunkLevel.isLoaded` directly, which is correct here and on every other MC version instead of
  only the one the numbers were guessed for.

  With the buckets right, the picture inverts: droppable = 0. Every resident chunk is either FULL
  or the worldgen context ring that a FULL chunk requires. Nothing is sitting around waiting to be
  unloaded, and vanilla's unload path is healthy.

### Note on what the resident count means

A pre-gen's resident set is its FULL chunks plus the mandatory context ring around each of them, and
the frontier's perimeter grows with the radius being generated. On a radius-7500 square that reaches
tens of thousands of chunks legitimately. It is not a leak, which is why `throttleMaxAddedChunks`
defaults to 0 and memory is bounded by `throttleMaxHeapPercent` instead. What must stay bounded is
the number of FULL chunks held at once -- the dispatch limit and `pregenSettleMaxHeld` -- and that is
what 3.4.1 got wrong by holding an uncapped settle frontier.

## [3.6.0] - 2026-08-20

This is the release that actually fixes the unbounded chunk retention reported on 2026-08-19.
Everything between 3.5.0 and 3.5.5 was built against theories that measurement later disproved.
Those entries are left in the changelog as written, because each one is a real if secondary
improvement and because the wrong turns are worth reading.

### Fixed

- A pre-gen could hold the entire world open. The cap that was supposed to stop it was counted in
  the wrong unit.

  A held chunk does not cost one chunk. Its ticket sits at FULL level, and vanilla's distance manager
  propagates that level outward one ring at a time, so a single held ticket keeps a whole
  neighbourhood resident with it. Measured on a live 1.21.11 server: 20 held tickets -> 3,507
  resident chunks; ~400 held -> 10,167 resident -- roughly 25 resident chunks per held ticket at
  pre-gen clustering.

  `pregenSettleMaxHeld` counts TICKETS. Its 3.5.0 default of 8192 therefore authorised on the order
  of two hundred thousand resident chunks, and 3.4.1 -- which had no cap at all, because the setting
  did not exist yet -- let the window hold the entire un-closed frontier. That is how a live server
  reached 75,045 resident chunks and died to the tick watchdog.

  The default is now 256 (about 6,000 resident chunks on that measurement, which an 8 GB heap
  carries comfortably), the minimum is 16, and the setting documents the multiplier everywhere it
  appears. It is a memory setting.

- Ticket removal, the unload pass, level propagation, the settle window's release logic: all
  investigated, all innocent. The counts that proved it are the ones `/cs debug` now prints.

### How it was finally found, since the method is the transferable part

Six theories were reasoned out and shipped against before anything was counted, and all six were
wrong. What ended it was measuring the thing itself rather than a proxy: first Chunksmith's own
ticket ledger (20 outstanding against 3,507 resident, so not ours), then a tally of every ticket on
every resident chunk by type (138 tickets holding 3,507 chunks, so not a leak at all but a
multiplier).

## [3.5.5] - 2026-08-20

### Added

- Chunksmith can now say WHY a drain is not freeing chunks. A drain ran its full ten-minute
  ceiling and freed 30 chunks out of 22,067, with the pregen paused, and nothing in the mod could
  distinguish the two possible causes: chunks not ELIGIBLE to unload (their tickets are still held)
  versus eligible work not getting done. Three releases were spent making the unload pass faster on
  the assumption it was the second. Reading `ChunkMap.processUnloads` shows it cannot be: its
  `toDrop` loop consults no budget at all, and its `unloadQueue` drain runs
  `while (unloadQueue.size() - 2000 > 0 || haveTime())`, so vanilla drains that queue down to 2000
  entries even when `haveTime` is false.

  `/cs debug` now reports `visible`, `toDrop`, `unloadQueue`, `pendingUnloads` and `hasTickets`,
  with a plain-English verdict, and the drain start/finish lines carry the same numbers. `toDrop`
  is the one that matters: zero, while chunks are resident, means nothing is eligible and the
  problem is tickets. All five read identically on every supported version (1.20.1 through 26.3),
  so this needs no version handling.

### Changed

- `throttleMaxAddedChunks` now defaults to 0 (off). On a live server it closed at 22,000 chunks
  while the heap sat at 40 percent, and stuttered a healthy run down to 60 chunks per two minutes. A
  chunk count cannot be tuned to mean the same thing on two worlds. Memory is governed by
  `throttleMaxHeapPercent` and load by tick health; this remains available as an expert knob.

## [3.5.4] - 2026-08-20

Three fixes for things the first live test of the 3.5.2/3.5.3 gates exposed within ten minutes.

### Fixed

- The drain's own log lines never appeared. `ChunkResidency` logged through `java.util.logging`,
  which the loaders do not route into the game log, so 3.5.3's drain lifecycle reporting ran and
  went nowhere. Switched to slf4j, which every other logging class in the mod already uses.
  (`GsonConfig` and `TaskScheduler` still use JUL and are equally invisible -- `TaskScheduler` logs
  uncaught generation-task exceptions that way.)

- A gate holding dispatch got the SMALL unload budget, so nothing unloaded and the gate never
  reopened. The larger idle budget was conditional on a post-run drain only. But a mid-run hold is
  the same situation -- nobody is playing, nothing is generating, and unloading is the only thing
  that can end it. Measured: a residency hold ran for the full 120-second never-wedge window and the
  resident count went UP by 196 instead of falling, so the run resumed straight into the gate again
  and stuttered. The full budget now applies whenever nobody is online and generation is stopped by
  one of our own gates, and housekeeping stays armed for the same window.

- The settle frontier froze at its cap during a hold and blocked its own recovery. A held chunk
  is released once its neighbours exist, and neighbours only arrive from new dispatches -- so with
  dispatch gated the frontier can never complete, and it sits at `pregenSettleMaxHeld` holding
  tickets that prevent the unloading the gate is waiting for. Entering a hold now hands every held
  ticket back, without retiring the window: when the gate opens, the next arrivals build a fresh
  frontier. Third distinct form of the same bug, a mechanism suppressing the recovery it is waiting
  on.

## [3.5.3] - 2026-08-20

### Fixed

- `/cs debug` answered "An unexpected error occurred trying to execute that command". The new
  residency snapshot contained a literal percent sign, and `Sender.sendMessagePrefixed` runs its
  message through `String.format`, which read it as a format specifier and threw. The snapshot no
  longer contains one, and a test now asserts that and then formats the string to prove it. The
  original tests exercised `describe()` in isolation; the bug lived in the seam between it and the
  sender.

## [3.5.2] - 2026-08-20

Instrumentation, plus the throttle change the instrumentation immediately justified: this release
bounds a pregen by measuring the heap rather than by counting chunks.

3.5.1 fixed the orphaned unload backlog and was, on a real server, largely right: no tick overruns,
the heap down from 107% of an 8 GB Xmx to a third of it, and no restart needed. But an idle server
still did not return all the way to its pre-run tick cost, and there was no way to tell whether the
drain was still working, had succeeded, or had quietly given up -- only to infer it from tick times.
That is how the 3.5.0 defect survived review in the first place.

### Added

- The drain now says what it is doing. One line when a run's drain starts (chunks resident, and
  how many of them this run added) and one when it ends, naming the outcome -- back to where the run
  started, stopped falling because the rest is pinned by something that is not ours, or the
  ten-minute ceiling -- with how many chunks were freed, how many remain above the starting point,
  and how long it took. Two lines per run. It is logged as a WARNING rather than information when
  chunks are left behind, because that is the case an operator actually needs to see, and the case
  that could not be distinguished from success before.

- `/cs debug` prints a chunk-residency snapshot on every invocation, whichever way the toggle
  went: resident count, the run's baseline, how many this run added, whether a drain is in progress,
  and how the last one ended. Until now the only way to read residency was to set a low
  `throttleMaxAddedChunks`, start a run and read the backpressure line -- which perturbs the thing
  being measured and cannot be done at all on an idle server.

### Fixed

- Bound the run by MEASURING MEMORY instead of counting chunks. Three releases have tried to bound
  a pregen with a proxy -- queued writes, LOD queue depth, resident chunks, chunks added since the
  run started -- and each was wrong on a live server in a different way. An absolute chunk cap fired
  on chunks that were never ours. A delta cap did not fire at all while the heap filled to 107% of
  `-Xmx`, because the run had been resumed on an already-loaded server. A chunk is worth wildly
  different amounts of heap depending on the entities and block entities that came with it, so no
  chunk count means the same thing on two worlds. New `throttleMaxHeapPercent` (default 85, 0
  disables) stops dispatch when the heap stays above the threshold for several consecutive samples,
  and resumes only once there is 15 points of headroom again. Confirmation over several samples is
  what stops ordinary uncollected garbage from tripping it. The chunk counters remain, for the cases
  they are genuinely good at.

- A drain could be convicted of stalling when it was never given a budget to work with. The unload
  floor is 2 ms while players are online and 10 ms when the server is empty; the "no progress for 30
  seconds" give-up made no distinction, so a drain running at 2 ms next to a player loading chunks
  was almost guaranteed to be declared stuck. Measured: a drain gave up while one player was online,
  that player logged off, and the server then sat at 71.5 ms per tick with the heap at 107% and did
  not recover until it was restarted. The no-progress clock now only advances while the drain is
  actually being given the full budget, so a give-up can only ever mean "we tried properly and it
  would not move".

- A drain was a one-shot that could be lost for ever. Nothing re-armed it when the thing blocking
  it went away. The moment the last player leaves, an outstanding drain is resumed.

- `/cs debug on` and `/cs debug off` were rejected by the command parser. The command has always
  accepted an explicit on/off argument, but only the bare toggle was registered in the loaders'
  command trees, so anything after `debug` failed to parse. Registered on all three loaders.

## [3.5.1] - 2026-08-20

3.5.0's residency work was right about the problem and wrong in two ways that only a live server
could show. Both were found within an hour of deploying it, on the same world that produced the
original report. 3.5.0 was never published to Modrinth; the config key renamed below therefore
exists on exactly one server, which has been updated by hand.

### Fixed

- A finished pregen orphaned its own unload backlog, and the server never recovered without a
  restart. Measured on a 1.21.11 dedicated server: 39,064 chunks still resident nineteen minutes
  after the pregen was paused, with no players online -- 51.4 ms per tick (P95 59.3), a stall of
  almost exactly 2000 ms every ~65 seconds, and the heap pinned at 8.7 GB of an 8 GB `-Xmx`. After a
  restart the same server measured 0.2 ms per tick and 792 MB. A 19.5-hour idle log from the same
  build contains zero "Can't keep up", so it is running a pregen that causes this, not the build
  sitting there.

  The cause was 3.5.0's own change. It armed chunk-system housekeeping every tick *while a task was
  active*; when the task ended, that stopped, and the remaining backlog was left to vanilla's
  `ChunkMap.tick(haveTime)` -- which does approximately nothing once the tick is over budget, which
  it is precisely BECAUSE of the retained chunks. The 2 ms unload floor added in 3.5.0 could not
  help, because on an idle server nothing armed the hook that would have spent it.
  - `ChunkResidency` now publishes every tick, running or not, and carries a DRAIN state: ending a
    task declares a debt that keeps the unload pass armed until residency is actually back to where
    the run started. The drain ends on success, or when the count has not moved for 30 s (the
    remainder is pinned by players or another mod and no further pass will shift it), or after ten
    minutes flat. All three exits are unit-tested against an injected clock.
  - The unload floor is now 2 ms normally and 10 ms when nobody is online and a drain is
    outstanding. 2 ms is tuned for "do not disturb a live server", which is the wrong constraint
    for an empty one. Still bounded and still self-limiting, so it cannot become the unbounded pin
    that 3.2.0 fixed.

- The residency gate measured the wrong thing and closed on chunks that were not ours.
  `throttleMaxLoadedChunks` capped the ABSOLUTE resident count, so on a server already sitting near
  the cap it tripped immediately and stayed tripped, stuttering a run at the never-wedge interval to
  roughly 0.9 chunks/sec -- worse than the runaway it was added to prevent. Renamed to
  `throttleMaxAddedChunks` and measured as a DELTA against residency captured when the run starts.
  What a pregen can be held responsible for is what it added; everything already there belongs to
  the server. The backpressure message now reports both numbers.

- The settle window could only release when new work arrived, so holding dispatch stopped it
  draining. `ChunkSettleWindow.releaseDue()` had exactly one production caller, inside `offer()`.
  With the residency gate holding dispatch there are no arrivals, so the frontier could not shrink,
  so residency could not fall, so the gate stayed shut: it suppressed its own recovery. Live windows
  are now registered with `ChunkSettleSupport` and pumped once per server tick, so a release depends
  on time passing rather than on more work being dispatched. Drained windows drop themselves rather
  than requiring the adapter to remember to deregister.

### Changed

- `throttleMaxLoadedChunks` is now `throttleMaxAddedChunks` (default 20000, 0 disables). Its meaning
  changed, so the key changed with it rather than silently redefining what an operator had already
  set.

## [3.5.0] - 2026-08-19

### Fixed

- A pregen could drive the server to 75,045 resident chunks and then keep going, until the
  watchdog killed it. Observed live on a 1.21.11 Fabric server: a run at 6.95% was holding about
  ten times the chunks its sweep frontier could account for, the I/O throttle was pinned at its
  floor (`1/50`), throughput had fallen to ~5 chunks/sec and the estimate had grown past 42 hours.
  The crash itself came from elsewhere -- an unrelated datapack tick function walking 11,613
  entities -- but a server in this state has no margin left for anything else to go wrong, and
  nothing in Chunksmith could see it happening.

  Three separate mechanisms, each individually defensible, formed a loop that only tightened:
  - The throttle measured everything except what mattered. Tick time, per-chunk latency, the write
    queue and the LOD sink all measure the rate work goes IN. Nothing measured what had piled up
    and not gone OUT, so the resident chunk count was invisible to every signal the mod had.
  - A server that has fallen behind stops unloading entirely. 3.2.0 fixed a 60-minute CPU pin
    (mod_support #11) by handing vanilla's own `haveTime` budget to the unload pass instead of a
    hardcoded "unlimited". That was correct, and it created the opposite failure: once the tick is
    over budget, `haveTime` is false for the whole tick, so the unload pass does nothing at all.
    More resident chunks then cost more to tick, and the server falls further behind.
  - Backing off made it worse. A settle window's ticket releases are driven by new arrivals, and
    housekeeping was only armed by ticket mutations. Cutting dispatch to 1 therefore also cut the
    rate at which chunks were handed back -- the throttle was throttling the cure.

  What changed:
  - Chunk residency is now a first-class throttle signal (`ChunkResidency`, published once per tick
    from the server thread). Past `throttleMaxLoadedChunks` (new, default 20000, 0 disables)
    dispatch stops entirely until the server has unloaded back to half of it -- the same hard gate
    the write-queue backlog already had. A run can never wedge on it: if residency stays over the
    cap for two minutes the gate opens anyway and says so, because a Chunksmith that silently
    stopped working is worse than a slow one.
  - The unload pass now gets a guaranteed floor of 2 ms per tick (`haveTime` OR 2 ms, whichever is
    greater), shared across dimensions rather than per-dimension. A healthy server behaves exactly
    as it did in 3.2.0 -- `haveTime` is true and the floor is never consulted. A starved one drains
    its backlog steadily instead of not at all. 2 ms of a 50 ms tick cannot pin a core, which is the
    failure 3.2.0 was fixing.
  - Chunk-system housekeeping is armed every tick while a run is active, not only when a ticket
    moves.

- The settle window could hold chunks for an entire run, and on a resumed world usually did. Its
  rule -- release a chunk once all eight neighbours exist -- bounds the frontier only while every
  held chunk eventually gets its ninth neighbour. Chunks the run SKIPS are never offered, so a chunk
  bordering already-generated ground or the edge of the shape never completes and was held until the
  task finished. That makes the leak worst on exactly the common case: re-running a pregen over a
  world that is already partly done. `pregenSettleMaxHeld` (new, default 8192, 0 = unbounded) caps
  the frontier and releases the oldest held chunk when it is exceeded -- age being the evidence that
  a neighbourhood is not coming. Evictions are counted separately from ordinary releases, because a
  run with many of them is a run worth looking at.

### Added

- **Chunksmith now says so when a dedicated server is carrying an LOD renderer it does not need.**
  One warning at startup naming what it found (Distant Horizons, voxy, or both), why it is not
  needed -- Chunksmith builds its own LOD data and serves it to each player's client, which injects
  it into the renderer THEY have -- and when keeping it is still the right call (serving vanilla DH
  clients that do not have Chunksmith). It is advice, not enforcement: nothing is disabled, nothing
  is declared incompatible, and Distant Horizons is never something Chunksmith `breaks` -- it is a
  renderer we feed. Nothing is said on an integrated server, which is a client and does need one.
  Wired on all three mod loaders.

- New settings, both reachable from `/cs set` like every other config key:
  `throttleMaxLoadedChunks` and `pregenSettleMaxHeld`.

## [3.4.1] - 2026-08-18

### Fixed

- LOD stopped being injected after the first disconnect, for the rest of the game session. Join a
  server, leave it, join again -- and from then on every LOD injection ended instantly with
  `the player left <dimension> while its LOD data was still being injected`, in every dimension, no
  matter where the player actually was. The regions downloaded correctly and were thrown away at the
  last step. Restarting Minecraft was the only way out, and only until the next disconnect.
  Introduced in 3.3.0; 3.3.0 and 3.4.0 are both affected.
  - 3.3.0's fix for mod_support #16 gave the injector a `stopRequested` flag, set on disconnect and
    cleared by an `arm()` call. Only the IN-BAND FALLBACK path called `arm()`. The HTTP backchannel
    -- the path used whenever the server has its port open, which is almost always -- never did, so
    the flag stayed true forever after the first disconnect.
  - The flag is now a per-session generation counter. An injection reads the current generation when
    it starts, so a stop can only end the work it was aimed at and no call site has to remember to
    arm anything. `LodInjector.arm()` is gone rather than fixed: it was a pairing that could be got
    wrong, and it was.
  - The abort message now names which of the two conditions fired. It used to announce a dimension
    change for both, so the session-ended case reported a portal the player had never walked through
    -- which is most of why this took a full session to spot.
  - Everything the mod does that is not client-side LOD injection was unaffected: pregeneration,
    the store, and the server's serving of it all behaved correctly throughout.

## [3.4.0] - 2026-08-13

### Fixed

- A player with Chunksmith but no LOD renderer could not reach their own client settings. 3.3.0
  added `/cslod set`, which is a server command that relays to the player's client over the
  `chunksmith:lod` channel -- and the server only relays to a client it has actually heard from. The
  client never said hello unless voxy or Distant Horizons was installed, so for everyone else the
  command answered with a refusal, and the two settings in `config/chunksmith-lod.properties` were
  reachable only by editing the file and restarting. That is precisely the situation the house rule
  exists to end, and the refusal text said so out loud rather than fixing it.
  - The client now sends its hello with no renderer installed as well. The wire format has always
    carried `hasVoxy`/`hasDh` and the server has always modelled both-false, so this needed no
    protocol change and older servers answer it exactly as they always did.
  - It stays an INTRODUCTION and nothing more: with no renderer the client never asks for an index,
    a summary or a region, and never enters the empty-store retry loop. The server answers with an
    empty hello, mints no token, scans no store, records no radius, and does not add the player to
    the store watch -- so nothing is sent that nobody could draw.
  - The server records the greeting (which is what `/cslod set` tests) and logs it once per player
    per session, naming the no-renderer case, rather than the previous silence.
  - The refusal text lost its "or you have no LOD renderer" half, because that is no longer a cause
    of it, and pointing a player at a config file for a problem they no longer have is worse than
    saying nothing.
  - Loading the client config at hello is now load-bearing rather than incidental: it is what tells
    the config where its file lives, and without it a `/cslod set` from a no-renderer client would
    have changed the value in memory and written no file at all.

- On Minecraft 26, Chunksmith's chunk-system housekeeping never actually ran. Every tick
  Chunksmith gives the chunk system a second nudge: push through the chunk tickets a pre-gen has
  just handed back so the finished chunks are free to go, run a time-budgeted unload pass so they
  actually leave memory, flush pending block changes, and tick the entity manager. On 1.20.x and
  1.21.x that nudge is attached to the END of the server tick, and it fires every tick. On the 26
  line it had been attached to a point the server tick only reaches while it is PAUSING because
  nobody is online -- a path that returns immediately, before the rest of the tick even runs. Two
  things guarantee that path is never taken during a pre-gen: `pause-when-empty-seconds=0` skips
  the check outright, and Chunksmith's own keep-awake deliberately resets the empty-server counter
  every tick so a running pre-gen is never paused. The hook was installed, was valid, and fired
  exactly zero times on every 26 server since the 26 line existed -- so on 26 the whole unload
  side of a pre-gen was left entirely to vanilla's single pass per tick. It now attaches to the
  end of the server tick on 26 too, the same place as every other Minecraft version. Confirmed by
  reading the compiled server (`javap -c`) on 26.1, 26.1.2, 26.2 and 26.3, and proven by recording
  the running server on 26.1.2: the hook is called zero times in 3.3.0 and once per tick in 3.4.0.

## [3.3.0] - 2026-08-12

### Added

- `/cslod set` -- the LOD client's own settings are now settable in-game. 3.2.4 brought every
  setting in `config/chunksmith/config.json` under `/cs set`, but the LOD client keeps its two
  settings somewhere else entirely -- `config/chunksmith-lod.properties`, on the CLIENT -- and those
  stayed file-only. A setting you can only change by editing a file and restarting is not a setting
  on a running game, and that applies on the client exactly as it does on the server.
  - `/cslod set` lists both settings with the value in force, `/cslod set <name>` shows one, and
    `/cslod set <name> <value>` changes it, applies it immediately and writes it to the file.
  - `sync-interval-seconds` is clamped ON WRITE to the 30s floor, so the file can never hold a
    number the client would refuse to honour; the command reports what was actually stored.
  - `reinject-on-join` can now be turned on, joined with, and turned back off without ever opening
    the config folder -- which is the entire point of a one-shot recovery switch.
  - The settings are held in a registry (`CsLodClientSettings`) and a coverage test fails BY NAME if
    a key in `CsLodClientConfig` is not reachable from the command, the same guard `/cs set` got.

### Fixed

- Cancelling a pre-generation could crash the server when C2ME is installed (mod_support #16). The
  settle window introduced in 3.2.4 holds a chunk ticket until a chunk's neighbours have caught up,
  then hands it back. Handing them ALL back -- at the end of a run, and far more abruptly on a
  cancel -- was done from Chunksmith's own worker thread, and a chunk ticket may only be touched on
  the server thread. Vanilla tolerated it. C2ME, which moves that machinery onto its own concurrent
  scheduler, did not: the ticket graph was corrupted mid-flight and the server came down with
  `ArrayIndexOutOfBoundsException`, then failed a second time while saving worlds on the way out.
  The release now runs on the server thread, like every other ticket operation beside it. Reproduced
  on demand before the fix and confirmed gone after it, with a test that was shown to FAIL on the
  previous release first.
- The LOD injector kept running after the world had gone. On a disconnect or a cancel it would
  carry on handing regions to your renderer -- observed still logging progress 45 seconds after the
  server had stopped. It is now told to stop, and stops at the next region.

### Deprecated

- Folia is deprecated. The plugin still declares `folia-supported` and still runs on Folia in this
  release, so nothing breaks today -- but Folia is no longer a tested platform and support will be
  REMOVED in a future release. Chunksmith's Folia test cells could not be kept working, and a
  platform we cannot test is a coverage claim nobody can verify. Paper remains fully supported and
  tested. If you run Chunksmith on Folia and want that to continue, say so on the issue tracker.

## [3.2.4] - 2026-08-11

### Added

- **`/cs set` -- every setting is now readable and writable in-game.** A setting you can only change
  by editing a file and restarting is not much use on a running server. Only two of the thirteen
  settings had a command; the rest, including the three new settle keys, could not be changed on a
  running server at all.
  - `/cs set` lists every setting with the value in force, `/cs set <name>` shows one, and
    `/cs set <name> <value>` changes it and saves it immediately.
  - Values with a legal range are clamped as they are written, not only as they are read, so the
    file can never hold a number the mod would refuse to honour. The command reports the value that
    was actually stored rather than echoing what you typed -- ask for a settle radius of 40 and it
    tells you it is 16.
  - A value that cannot be understood at all -- a word where a number belongs, a language that is
    not shipped -- is refused, rather than quietly becoming a default.
  - `/cs silent` and `/cs quiet` still work and are unchanged. Both now PERSIST, which they did not
    before: they used to change the running value and forget it at the next restart.
  - On Paper/Folia the three `pregenSettle*` settings report that they do not apply rather than
    accepting a value that is ignored. Bukkit does not manage chunk tickets, so there is no window
    to hold open.

### Fixed
- Other mods can build on freshly pregenerated land again. A pregen added a chunk ticket, generated
  the chunk and dropped the ticket the instant the future completed. For pure terrain that is
  exactly right and it is what keeps a run's memory flat -- but a mod that reacts to "a new chunk
  appeared" and does its work on a later server tick found the chunk, and everything around it,
  already unloaded. It could not build, so it deferred, and it kept deferring for the whole run.
  Reported against Millenaire (mod_support #14), whose villages simply never appeared in
  pregenerated land: measured on a NeoForge 1.21.1 pregen, 309 spawn attempts and 309 deferrals,
  zero villages.
  - A chunk's ticket is now held until all eight of its neighbours have also been generated, plus a
    short delay. What is held is therefore the sweep frontier and nothing else -- bounded by the
    shape of the pattern rather than by a guessed number, and it shrinks to nothing as the run
    finishes.
  - The rule is deliberately about chunks, not about any particular mod. Nothing in Chunksmith knows
    Millenaire's name; anything that builds on newly generated chunks benefits, and anything that
    does not is unaffected.
  - On by default. `pregenSettle: false` in `config/chunksmith/config.json` restores the old
    behaviour exactly -- release inline, allocate nothing -- which is the right setting for a pure
    terrain pregen with no such mods installed, where holding the frontier costs memory and a little
    throughput and buys nothing. `pregenSettleDelayTicks` (default 40, i.e. two seconds) tunes how
    long a chunk lingers after its neighbourhood closes, and `pregenSettleRadius` (default 7 chunks,
    maximum 16) sets how much ground the trailing sweep loads together -- sized to the largest
    footprint a mod is likely to want at once.
  - Note for upgrades: an existing config is never rewritten, so these keys will not appear in a
    config written by an earlier version. They take their defaults regardless; delete
    `config/chunksmith/config.json` and restart to get a fresh one that lists them.
- LOD data is no longer re-injected into the renderer on every single world join. Which regions had
  already been handed to voxy / Distant Horizons was remembered only in memory, and that memory was
  thrown away on disconnect -- so every join re-decoded and re-pushed the entire in-range store,
  whether or not the renderer already had every bit of it. On a large pregenerated world that is
  minutes of CPU on a background thread at every single join, for terrain that was already drawn.
  Reported by Maker261 (mod_support #15) on a two-core machine, where it is impossible to miss.
  - The claim set is now written to disk as `.injected`, one per dimension, next to the region
    files it describes -- the same `x,z=token` line format and the same atomic `.part`+move
    discipline the download manifest already uses. A join now starts from what the last session
    actually injected instead of from nothing.
  - A region whose token has MOVED is still re-injected. That is the whole point of tracking the
    token rather than the coordinates, and it is what keeps a pregen that is still growing the
    region under the player's feet from freezing at whatever it was when they first joined.
  - The file records WHICH renderers it was written for. Install Distant Horizons alongside an
    existing voxy setup and the epoch no longer matches, so everything is injected once into the
    renderer that has never seen it, rather than being skipped forever.
  - `reinject-on-join` (new, in `config/chunksmith-lod.properties`, default `false`) forces a full
    re-injection for one session. It is the escape hatch for the case the epoch cannot see: a
    player who deletes or resets their renderer's own database still holds a `.injected` that
    honestly describes what we sent, and we would otherwise believe them. Deleting the `.injected`
    files does the same thing.

## [3.2.3] - 2026-08-04

### Added
- Pregeneration now verifies its own work. A chunk counted as "generated" was only ever a claim:
  the counter is incremented when the load future completes, and a future can complete having done
  nothing at all -- which is exactly how 3.2.2's C2ME bug went unnoticed for two releases while
  every counter and log line reported success. At the end of a run Chunksmith now takes a spread of
  up to 32 chunks it says it generated and asks the world whether they are actually on disk. If any
  are missing it says so loudly, with the count and example coordinates, instead of reporting a
  clean finish. Costs at most 32 status reads, once, per run.
  - Deliberately quiet when it cannot get an answer (busy or shutting-down server): only a
    definite "not on disk" is ever reported.
- The end-of-run drain now happens for every task rather than only LOD-enabled ones, so a task no
  longer declares itself finished while its own dispatches are still outstanding. Previously a
  non-LOD run could under-report by up to the dispatch limit.

### Changed
- MC 26.3 rebuilt onto `26.3-snapshot-7` (was snapshot-6), Fabric API `0.156.2+26.3`,
  `pack_format` 95 (was 94). Every 26.3 snapshot so far has bumped the resource pack format by
  exactly one, so each build is snapshot-exclusive by design -- `3.2.2+26.3` remains available and
  listed for snapshot-6.

## [3.2.2] - 2026-08-04

### Fixed
- **Pregeneration silently generated nothing when C2ME was installed (Fabric, all versions).**
  Reported as mod_support #13 on Minecraft 1.21.1 Fabric: Chunksmith reported thousands of chunks
  generated, in effectively zero seconds, and no terrain was written. Every Fabric build from 3.2.0
  onward was affected on every Minecraft version, not only 1.21.1.

  Root cause: 3.2.0 propagated the C2ME ticket-race guard fleet-wide, which correctly skips the
  forced `runDistanceManagerUpdates()` call when C2ME is present. But that call is also what builds
  the `ChunkHolder` for the chunk ticket Chunksmith had just added, and the follow-up
  `getChunkFutureMainThread(x, z, FULL, create)` was still being passed `create = false`. With no
  holder and no permission to create one, it returned an immediately-completed FAILED `ChunkResult`
  ("unloaded chunk"). A failed `ChunkResult` is not an exception, so the completion callback saw a
  null throwable, released the ticket, and counted the chunk as finished. The result was a pregen
  that reported complete success at impossible speed while doing no work.

  Fix: when either C2ME or Moonrise is present, `getChunkFutureMainThread` is now allowed to create
  the holder itself (`create = true`). The forced distance-manager call stays skipped under C2ME, so
  the 3.1.5 ticket-race crash fix is preserved. Moonrise already used this exact mechanism for the
  same underlying reason.

  Verified by disk state rather than by Chunksmith's own progress counter: a fixed 4225-chunk
  selection now writes 4225 chunks at `minecraft:full` into the region files with C2ME installed,
  matching the no-C2ME control exactly. Before the fix the same selection wrote 49.

## [3.2.1] - 2026-08-03

### Added
- Voxy LOD support on Fabric 1.21.1 and NeoForge 1.21.1, via the `m3t4f1v3` fork of voxy
  (github.com/m3t4f1v3/voxy, `multiversion` branch). Upstream voxy has never published a build
  for either of these cells (Fabric 1.20.1/1.21.1, or any NeoForge line), so Chunksmith's voxy
  adapter previously compiled out entirely on both. The fork's NeoForge cell is a genuine native
  NeoForge port (its own mojmap-compiled entrypoints, not a Sinytra Connector repackage), which is
  what makes it compatible with Chunksmith's own mojmap-native NeoForge build -- the same
  Connector-repackage forks that were rejected before remain unusable, only this one fork's direct
  compile target is viable. `_codegen/compat.py`'s `has_voxy()` now recognizes both cells; the
  `_real` voxy adapter (`CsLodVoxyInjector`, `VoxyLodSink`, `VoxyTarget`, `VoxyRadius`) is compiled
  in on both, and both were verified end-to-end on the LOD functional render gate (server pregen,
  client join, region fetch + inject, EYEBALL-confirmed terrain render) before release.

### Scope
- Only two jars change in this release: `chunksmith-3.2.1+1.21.1.jar` (Fabric) and
  `chunksmith-3.2.1+1.21.1-neoforge.jar` (NeoForge). Every other cell is unchanged and remains at
  `3.2.0` -- there is nothing in this release for them to receive.

## [3.2.0] - 2026-08-03

### Added
- Universal LOD generation on the Bukkit/Paper/Folia plugin. The plugin line previously
  shipped with LOD generation hardcoded off; it now generates LOD data by default, matching
  the Fabric/Forge/NeoForge behavior, using the same pregen-time hook the mod side already
  used. No configuration needed -- `lod-enabled: false` still turns it off for admins who
  want pregen without LOD.

### Fixed
- Housekeeping-hook stall under a large chunk-unload backlog (issue #11). The shared
  per-tick housekeeping mixin (every Fabric/Forge/NeoForge cell) called
  `chunkMap.invokeTick(() -> true)`, discarding vanilla's real per-tick time budget
  (`haveTime`, already passed in and unused) and letting the unload loop run with no time
  limit every tick. A backlog of 13k+ chunks pinned the server thread for over 50 minutes
  CPU time on one reported world. Fixed by passing the real `haveTime` through -- shared
  plumbing, so every cell picks up the fix automatically. Load-tested 62.5 minutes
  continuous on the exact reported configuration (144,433 chunks processed, zero stalls)
  and boot-verified across the rest of the matrix.
- Plugin: `IncompatibleClassChangeError` extracting LOD biome data on some Paper builds.
  Bukkit's `Biome` type changed from a class to an interface across Paper API generations
  within the same Minecraft version line; a plugin jar compiled against one shape could
  throw at runtime against a server built against the other. Fixed by resolving the biome
  through the stable `org.bukkit.Keyed` interface instead of the concrete `Biome` type, and
  by making LOD extraction failures fail loud (logged) instead of silently doing nothing.
- C2ME compatibility guard was only wired into one Fabric cell. A ticket-race workaround
  for running alongside the C2ME concurrency mod (added for Fabric 1.21.11 in 3.1.5) is now
  applied on every Fabric/Forge/NeoForge cell. No behavior change where C2ME is absent --
  Forge and NeoForge never set the detection flag that arms it.

### Changed
- Version numbering reconciled fleet-wide. Every cell (Fabric, Forge, NeoForge, and the
  plugin, across every supported Minecraft version) now reports `3.2.0`. Previously the
  plugin tracked `3.1`, most mod cells tracked `3.1.1`, and two cells (Fabric 26 and Fabric
  1.21.11) had drifted ahead to `3.1.4`/`3.1.5` on earlier fixes that never got a version
  bump recorded here.

## [3.1.5] - 2026-07-29

### Fixed
- Fabric 1.21.11: C2ME chunk-ticket race that could crash the server (`FabricWorld.getChunkAtAsync`).
  Every chunk request forced an immediate, synchronous `runDistanceManagerUpdates()` call right after
  adding a ticket, instead of letting the distance manager process tickets on its own once-per-tick
  cadence. Vanilla only ever runs that update once per tick from one place, so ticket-map mutation and
  iteration stay serialized; forcing it here re-entered that code far more often than vanilla ever
  would. C2ME rewrites the chunk ticket/distance manager onto its own concurrent scheduler, and this
  out-of-cadence forcing could trigger a race there -- observed as a server crash, NPE in
  `Long2ByteOpenHashMap` iteration ("this.wrapped" null) while ticking chunk tickets, reproduced on the
  "Zion" world after starting a Chunksmith pregen with C2ME installed.
- Chunksmith now detects C2ME at init (`PlatformCompat.ENABLE_C2ME_TICKET_COMPAT`, mod id `c2me`) and,
  when present, skips the forced call -- the newly added ticket is picked up by C2ME's own scheduler on
  its next pass instead of racing it. No behavior change when C2ME is absent. Scoped to the Fabric
  1.21.11 platform-adapter variant (`compat_platform.py` "a2e3c49d5235"); the detection flag itself is
  shared plumbing (harmless no-op on every other cell until wired into their variants too).

## [3.1.4] - 2026-07-28

### Changed
- **D16: the platform adapters are single-sourced.** The 8 per-cell adapter classes
  (`Fabric`/`NeoForge` x `Player`/`Sender`/`Server`/`World`) were the LAST hand-copied master in
  the mod -- **104 files across the 26 build cells**. They now live in
  `_codegen/compat_platform.py` and are materialised into each cell's `gen/` by `cog-gen.ps1`
  (new Step 3d), exactly as `Border` was in Step 3c. **Every cell's `src/main/java` is now empty:
  100% of Chunksmith's Java comes from the one cog source of truth.**
- The adapters carry real MC-era drift, so they are stored as WHOLE-FILE era variants plus a
  measured cell->variant map, which is the house pattern for this (cf. bank-vault's `compat_*.py`).
  FabricWorld had 9 distinct bodies across 10 cells and NeoForgeWorld 11 across 16; on 26 the
  `*World` classes are a structural fork (different interfaces implemented, extra fields, an extra
  ticket block), not a rename set, so inline predicates would have been the wrong shape.
- Exactly ONE genuine loader difference exists in the whole set -- `ChunksmithForge` vs
  `ChunksmithNeoForge` in `NeoForgeServer`. Everything else is version drift.

### Added
- `scripts/verify-platform.py` -- the D16 hash oracle. Default mode checks what
  `compat_platform.py` materialises against each cell's generated `gen/` tree; `--against-git <ref>`
  checks it against the pre-migration committed copies. Non-zero exit on any mismatch, so it can
  gate a build.

### Verified
- **Hash oracle, twice: 104/104 byte-identical** (line endings normalised -- git rewrites those on
  checkout anyway) against the pre-migration copies at the previous commit, and again against the
  freshly generated `gen/` trees after all 26 cells were regenerated.
- **All 26 cells rebuilt: 26 OK, 0 failures, 0 javac warnings.**

### Note
- An analysis pass flagged the missing `LodSupport.offer` hook in 18 of 26 cells as unintended
  drift, citing same-version Forge/NeoForge pairs that differ. **It is not drift.** Those 8 cells
  are exactly `compat.has_lod()` -- verified by running the predicate across the cell list against
  the hook's real locations, 8/8. Forge's only Distant Horizons line is 1.20.1, so Forge/1.21.1
  correctly has no hook. Recorded so the next pass does not "fix" the LOD curation into cells that
  cannot use it.

## [3.1.3] - 2026-07-28

### Changed
- **Fabric 26.3 cell moved to MC 26.3-snapshot-6** (from snapshot-5): fabric-api
  `0.155.3+26.3` -> `0.156.1+26.3`, `pack_format` `93` -> `94`, and the exclusive
  snapshot pin `depends.minecraft` `26.3-alpha.5` -> `26.3-alpha.6` (Fabric normalizes
  `26.3-snapshot-N` to `26.3-alpha.N`). The snapshot-5 build stays listed on Modrinth;
  this jar does not claim it.

### Notes
- **No source change required.** Snapshot-6 is a large MC release -- it rewrote the
  worldgen noise stack (`NormalNoise.NoiseParameters` deleted, `Registries.NOISE`
  retyped, `DensityFunction` gained an abstract `domainAxes()`, `ImprovedNoise` /
  `PerlinSimplexNoise` removed) and reworked the terrain render path
  (`ChunkSectionLayer.pipeline(boolean)`, `LevelRenderer.prepareChunkRenders` gained a
  flag, `DynamicUniforms` -> `DynamicGpuData`). Chunksmith references NONE of those
  symbols: it drives pregeneration through the server-facing chunk APIs only, so the
  overhaul does not reach it (verified by scanning all 346 source files).
- The 26.3 LOD functional gate remains untestable: Distant Horizons still ships no
  26.3 build upstream.

## [3.1.2] - 2026-07-21

Adds Minecraft 26.3-snapshot-5 (Fabric). The 26.3 Fabric jar is rebuilt against 26.3-snapshot-5 (Fabric API 0.155.3+26.3, pack_format 93). The mod loads and renders in-world on the snapshot's reworked GPU/shader ("renderpearl") pipeline with no source changes -- the LOD mixins and the Distant Horizons / voxy adapters apply cleanly. Verified in-world on the headless client harness. The 26.3 Fabric jar's dependency is pinned to 26.3-snapshot-5 exclusively, per the per-snapshot compatibility policy for the rendering line.

## [3.1] - 2026-07-16

Stable plugin release (Paper / Spigot / Folia) of the 3.1 line. The Bukkit plugin is a server-side pre-generator only -- it has no LOD/distant-terrain code (there is no plugin-side renderer), so it is functionally unchanged from the 3.1.0 betas. Rebuilt at 3.1 for the stable line across the 1.20.x, 1.21.x, and 26.x families.

## [3.1.1] - 2026-07-16

Stable release. This promotes the entire 3.1.0-beta line to a stable build -- no issues were reported on the betas -- and adds Minecraft 26.3-snapshot-4 (Fabric). All 29 mod jars (Fabric, NeoForge, Forge across the 1.20.x / 1.21.x / 26.x families) are rebuilt at 3.1.1.

Everything from the 3.1.0 betas is now stable:

- One jar does everything: Chunksmith-Client is merged in, so a single mod handles both server-side chunk pre-generation and the multiplayer distant-terrain (LOD) delivery -- no separate client mod to install. (3.1.0-beta-1)
- Fixed a main-thread memory blowup when serving LOD index requests, and added periodic client/server checksum sync. (3.1.0-beta-4)
- Fixed cross-dimension LOD leakage and delivery to players who joined before pre-generation had data. (3.1.0-beta-2 / beta-3)
- Forge 1.20.1: the LOD network channel is optional again, so a client without Chunksmith can join a Chunksmith Forge server. (3.1.0-beta-5)

### New in 3.1.1

- Minecraft 26.3-snapshot-4 support (Fabric); resource pack_format 92.

## [3.1.0-beta-5] - 2026-07-14

**On Forge 1.20.1, a player who did not have Chunksmith could no longer join a server that did.** The mod
is meant to be optional on the client -- it is a server-side pre-generator, and the client half only adds
distant terrain for players who want it. But since 3.x the server registered its `chunksmith:lod` network
channel as *required*, so Forge's login handshake refused any client that lacked it: the player was kicked
at join with "Connection closed - mismatched mod channel list". This build makes the channel optional
again, so a vanilla-Forge client joins a Chunksmith Forge server exactly as it did on 2.2.3. The server is
unchanged for players who do have Chunksmith -- the channel simply is not negotiated to those who do not.

This was a regression from the 3.x LOD channel and it affected **Forge only**. NeoForge was already correct
(its channel was marked optional during the 3.1.0-beta-1 client merge) and Fabric never forced the client
(its play channels are inherently permissive). Only the Forge cell was missed.

Only the **Forge 1.20.1** jar changed. Every other cell is byte-for-byte identical to 3.1.0-beta-4 and is
unaffected.

### Fixed

- **Forge 1.20.1: the LOD network channel is now optional.** Both accepted-version predicates on the
  `chunksmith:lod` `SimpleChannel` are wrapped in `NetworkRegistry.acceptMissingOr(...)`, which accepts the
  "channel absent" sentinel the FML login handshake sends for a client that does not have the channel. A
  bare version-equality predicate rejected that sentinel, which marked the channel required and made the
  server refuse the client. Mirrors the NeoForge cell's `.optional()`.

## [3.1.0-beta-4] - 2026-07-13

**Every time a player asked "what LOD terrain is near me?", the server read every region file in the store
and hashed its contents -- on the main server thread.** On a 340-region, 850 MB store that is **205 MB of
memory allocated per request**, several times a second, in blocks big enough that the garbage collector has
to handle each one as a special case. A live server ran out of memory doing it, and then took **67 minutes**
to shut down. It is fixed: the answer is now built from each file's timestamp and size, off the main thread,
and the same request allocates **18 KB** -- **11,808x less** -- with **zero** of those collector pauses where
there used to be 38.

**Also new: your client now notices new terrain on its own.** Every few minutes it and the server compare a
single small checksum; if they differ, the client pulls only what changed. You no longer have to relog, or
walk somewhere, to see terrain a running pre-generation has just finished.

> ### Read this before you update
>
> **The LOD network protocol changed (v1 -> v2). Your server and every player's client must BOTH be on
> `3.1.0-beta-4` or later.** A mismatched pair will not exchange LOD data -- both sides refuse it, both say
> so in the log, and nothing else breaks (no crash, no hang, no stuck downloads) -- but the distant terrain
> will simply not be there. There is no way around this: the number the two sides compare to decide "do I
> already have this region?" is exactly the thing that had to change, and an old client asking the new
> question would re-download your entire LOD store every five seconds, forever. We would have traded a memory
> problem for a bandwidth one.
>
> **Update the server and the clients together.** On the first join after updating, each client re-downloads
> the regions in its view radius once -- it has no record of what it can vouch for yet -- and then never
> again.

### Fixed

- **The LOD index no longer reads the store to build itself, and no longer runs on the server thread.** To
  tell a client which regions it should have, the server used to open every region file near that player,
  read all of it, and CRC32 the bytes -- 205 MB of allocation per request on a real store, 74-173 ms of the
  tick each time, and because the buffers are multi-megabyte the JVM allocates them out of a special
  "humongous" path that forces a collection. Over five minutes of a player walking around, that was **38
  garbage-collection pauses, all of them attributed to exactly this**. It is why one server climbed to 100%
  memory during a pre-generation and could not save its worlds afterwards. The freshness marker for a region
  is now derived from its **modification time and size** -- which is all the question ever needed, because
  the question is only ever "is this the same file I already sent you?" -- and the scan runs on a background
  thread, one outstanding scan per player, so the tick does no I/O at all. Same request: **18 KB, under a
  millisecond, zero humongous allocations, zero GC pauses.**
- **The client was doing the same thing to its own store, and nobody ever noticed.** On every index it read
  and hashed every region file it had, for the same reason. A server dies loudly and gets reported; a client
  with a big heap just stutters. It now records what the server told it about each region in a small manifest
  file beside the store, so the "do I already have this?" check is a lookup and one file-size stat.
- **The index can no longer be unbounded in size.** It was capped at 4,096 regions -- but a region can be
  7 MB, so that cap permitted a ~28 GB answer. It is now capped in **bytes** (2 GiB), and the scan is sorted
  nearest-first, so if a store is bigger than the cap what a client loses is the furthest terrain, and it
  gets that as it walks toward it.
- **A region that GREW is no longer downloaded and then thrown away.** The client remembered which regions it
  had drawn by their coordinates alone -- which answers "have I ever drawn this?", not "have I drawn *this
  version* of it?". A pre-generation does not only create new regions; it keeps growing the ones under you,
  for hours. The client would notice the change, fetch the bigger file, hand it to the renderer -- and the
  renderer's own bookkeeping would recognise the coordinates, drop the new data on the floor, and report
  success. You would have watched the far ring of terrain fill in while the ground under you stayed frozen at
  whatever it was when you joined. Regions are now remembered by coordinate *and* version.
- **A client on a too-old server is no longer left staring at an empty horizon in silence.** If you update
  your client before the server updates, the old server refuses your hello and answers nothing at all -- so
  the client has nothing to check a version against, and it used to note the silence only at debug level.
  You got no terrain and no explanation. It now says so plainly, once, in the log: no LOD data is on offer
  here, either because this server does not run Chunksmith (perfectly normal) or because it runs a version
  older than `3.1.0-beta-4`, and if you expected terrain then both ends need to be on the same version. It
  cannot tell those two cases apart -- an old server tells it nothing to tell them apart *with* -- so it
  names both instead of guessing. One line, once, and never silence.

### Added

- **Periodic checksum sync -- new terrain arrives while you stand still.** Every 300 seconds by default, the
  client asks the server for a one-line summary of the LOD regions in its view (a count and a single folded
  checksum) and compares it with its own. If they match, that is the end of it. If they do not, it pulls the
  index and fetches **only the difference**. No relog. No walking. It costs **22 bytes out and 34 bytes back**
  -- about 0.19 bytes per second per player -- and on the server it is roughly 86 syscalls and **not one byte
  of file content read**. One mechanism covers all three of "the server generated more", "a region I hold
  changed", and "I lost regions off my disk" (delete some and the next poll brings back exactly those).
- **`sync-interval-seconds` in `config/chunksmith-lod.properties`** (client-side; the file is written with
  defaults and comments on first run). Default **300**. **Values below 30 are clamped to 30** -- a config
  value is a suggestion, and a one-second poll must not become a denial of service against a server that is
  already busy pre-generating. No settings screen yet; that is `3.2`.

### Changed

- **`CsLodProtocol.VERSION` 1 -> 2.** Deliberate and unavoidable; see the notice above. The wire *layout* is
  unchanged -- what changed is the *meaning* of the index's freshness field (a CRC32 of the file's contents
  became an opaque timestamp+size token). Both ends check the version, both refuse a mismatch, and both name
  it in the log rather than failing quietly.
- **Moving a world between machines, or restoring it from a backup, now re-sends the LOD regions once.**
  Copying files changes their modification times without changing their contents, so every freshness token
  moves and connected clients re-fetch what is in their radius. That is the honest price of the fix, it is
  bounded, and it is once. The alternative failure -- a marker that says "unchanged" about a region that did
  change -- leaves a player looking at terrain that no longer exists with no mechanism that could ever
  correct it. A redundant download is a bandwidth bill; a stale region that is trusted is a bug you cannot
  see.

### Notes

- **This release rebuilds the eleven jars that carry the LOD feature** (Fabric 1.20.1 / 1.21.1 / 1.21.11 /
  26.1 / 26.2 / 26.3, NeoForge 1.21.1 / 1.21.11 / 26.1 / 26.2, Forge 1.20.1). The Bukkit/Paper/Folia plugin
  jars and the other mod jars have no LOD code path at all, so they are unchanged and remain at
  `3.1.0-beta-3` -- there is nothing in this release for them to receive.
- Everything above was measured on a real 340-region / 853 MB store with a real Distant Horizons client
  connected and a pre-generation running: server heap 18% of an 8 GB maximum, zero full collections, zero
  "Can't keep up" tick warnings, and a clean 22-second shutdown in the middle of the pre-generation -- the
  exact situation that previously hung for over an hour.

## [3.1.0-beta-3] - 2026-07-13

**The Overworld was showing up in the Nether. It is not any more.** If you went through a Nether portal on a
Chunksmith server, the distant terrain you saw there was not the Nether -- it was the Overworld's, pushed
into the Nether's sky. Grass, oceans and beaches, floating over the lava. Everything reported success while
it happened. This release fixes it, on both sides.

### Fixed

- **Distant terrain from one dimension no longer appears in another.** The client picked which dimension's
  LOD data to download from the FIRST dimension the server happened to list when you joined -- on any normal
  server, the Overworld -- and then never revisited that choice for the rest of the session. Walk through a
  portal and it kept downloading the Overworld's terrain and handing it to your LOD renderer, which drew it
  around you in the Nether. Neither Distant Horizons nor voxy checks that the terrain it is given belongs to
  the world you are in; they accepted it, saved it, and drew it. The client now tracks the dimension you are
  actually standing in, re-asks the server the moment you change dimension, and **refuses to inject any
  record that does not belong to the level in front of it.** Terrain from another dimension is never a
  substitute for this one's, and it is no longer treated as one.
- **The Nether's own LOD data is no longer silently skipped.** A second, independent bug, which would have
  kept the Nether empty even after the fix above. The client remembers which regions it has already drawn so
  a travel refresh does not re-push terrain you can already see -- but it remembered them by region
  coordinates ALONE. Region (0,0) is a different place in every dimension, so the moment the Overworld's
  (0,0) had been drawn, the Nether's (0,0) counted as "already done" and was dropped on the floor, for the
  whole session, without a word. Regions are now remembered per dimension, which is the only way a region
  coordinate means anything.
- **The server no longer serves an index for a dimension you are not in.** The list of regions near you is
  filtered by your renderer's range measured from YOUR position -- and a position only means something in a
  particular world. The server now answers with the dimension you are actually standing in, whatever was
  asked for, and says so in the log when the two differ. **This alone stops an already-installed
  3.1.0-beta-2 client from putting Overworld terrain in your Nether sky**, since the client files and draws
  the data under the dimension the server names.
- **Changing dimension mid-download no longer wastes the transfer.** A download in flight when you step
  through a portal is now cancelled -- on both ends -- instead of continuing to spend your connection on a
  world you have left, and the regions it had not reached are re-fetched for the dimension you are in.

### Notes

- The wire protocol is UNCHANGED (`CsLodProtocol.VERSION` is still 1). A beta-2 client and a beta-3 server
  interoperate, and the server-side correction above means such a client is partly fixed without updating --
  but only partly (it will still skip a region whose coordinates it drew in another dimension), so please
  update.
- Single-dimension play -- the overwhelmingly normal case, an Overworld-only pregen and a player who never
  leaves it -- behaves exactly as before.

## [3.1.0-beta-2] - 2026-07-13

**If you were already on the server when the pre-generation started, you now get the LOD data anyway.**
Until this build you did not, and nothing you could do in-game would fix it -- only leaving and re-joining.
Since a pre-generation takes hours, and people stay on the server while it runs, that was the normal case.

### Fixed

- **Joining before the server has any LOD data no longer costs you the whole session.** The client asked the
  server once, on join. If the store was empty -- which it always is until someone runs a pre-generation --
  the client logged one line and stood down for good: it never asked again, and the travel refresh never
  armed either, so no amount of playing or exploring brought the data in. Meanwhile the operator would start
  a pre-generation, the store would fill up over the next few hours, and every player already connected
  stayed blind to it until they thought to re-log. Now the client keeps asking (after 15s, 30s, a minute,
  then every two minutes -- a few bytes each time), **and** the server volunteers the news the moment its
  store has something to serve, so in practice the terrain simply appears. No re-log, no command, nothing to
  configure. The log says what is happening in both directions: *"the server has no pre-generated LOD data
  yet ... you do NOT need to re-log"*, and later *"the server NOW has LOD data for [...] -- fetching it"*.
- **The server no longer claims to have LOD data for a dimension it cannot serve a single region of.** A
  pre-generation creates its folder the moment it starts and only writes into it some time later, and the
  server was advertising that empty folder as data -- and issuing a download credential to go with it, which
  is how an operator could see one live token and zero files served. A dimension now counts when there is
  actually something in it.
- **A long session no longer quietly loses the fast download path.** Download credentials expire after ten
  minutes; a session lasts hours. Travelling far enough to pull in new terrain an hour after joining used to
  present an expired one, fail every fetch, and drop to the slow path for the rest of the session without
  ever saying so. The client now renews it before it can go stale.
- **The server no longer hands out a region it is still writing.** Pre-generation keeps each region file open
  and appends to it as chunks complete, so a copy taken mid-write is short: the client got part of a region
  and an error in its log. It always recovered on the next fetch, so this was invisible until now -- but now
  that players are told the moment the store comes to life, the very first region they ask for is one the
  server is in the middle of writing. A region is offered once the generator has finished with it.

### Notes

- **No protocol change.** The wire format and the protocol version are untouched. A 3.1.0-beta-2 client and
  a 3.1.0-beta-1 server work together, and so do a 3.1.0-beta-1 client and a 3.1.0-beta-2 server -- in fact
  an old client talking to a new server picks up a late pre-generation too, because the server's notice is
  simply its ordinary hello, sent again.

## [3.1.0-beta-1] - 2026-07-13

**One mod does everything now.** Chunksmith-Client -- the separate client mod that multiplayer LOD used to
require -- has been merged into Chunksmith and is discontinued. There is nothing else to install.

- **Singleplayer:** just Chunksmith. (Unchanged; this already worked.)
- **Multiplayer:** Chunksmith on the server *and* on the client. Same jar, both sides.
- **A server that only wants pre-generation:** just Chunksmith, exactly as before. Nothing new loads.

### Added

- **Multiplayer LOD is now built in.** Joining a Chunksmith server that has pre-generated LOD data, your
  client downloads it -- over the server's HTTP backchannel at network speed, or down the game connection
  if that port is not reachable -- and feeds it to whichever LOD renderer you have (Distant Horizons, or
  voxy on the cells where voxy exists). You see the whole pre-generated world at distance without ever
  having walked it. Everything the standalone client did, it still does: the store is the cache, so a
  re-join re-downloads nothing; the fetch repeats as you travel, so walking toward new terrain brings it in.

### Fixed

- **Installing Chunksmith and Chunksmith-Client together no longer crashes the game.** Both mods registered
  the same `chunksmith:lod` channel, and the second one to start died with
  `Packet type [id=chunksmith:lod] is already registered!` -- a hard crash on startup, with no explanation,
  for anyone who ran their own server and also joined someone else's. There is now exactly one registration
  of that channel, in one mod, so the collision cannot happen. If you still have the old client mod
  installed, the loader will tell you to remove it instead of crashing.

### Changed

- Chunksmith is now listed as **client-optional and server-optional**. It is genuinely both: an operator
  needs it server-side, a player joining that server needs it client-side, and a singleplayer user needs
  only the one jar.
- **Chunksmith-Client is discontinued.** Its existing builds keep working against this release -- the CSLOD
  wire format is unchanged and the protocol version is still **1**, so a 3.1 client talks to a 3.0.0-beta-4
  server and a 3.1 server serves a 1.0-beta-3 client. Nothing you have installed breaks. But there is no
  reason to keep it: remove it and Chunksmith does the job alone.

Bukkit/Paper/Folia are unaffected -- LOD is a Fabric/NeoForge/Forge feature and the plugin never carried it.

## [3.0.0-beta-4] - 2026-07-12

Security release. A full audit of the CSLOD network path found two flaws, both fixed here. Upgrading is
recommended for anyone running Chunksmith with LOD generation enabled, and especially on a server that
accepts connections from players you do not control.

### Security

- **A dimension name that arrived over the network was used to build a file path without being checked.**
  The CSLOD store turns a dimension id into a directory, and the value coming from the peer was trusted as
  written, so a malformed one could refer to a location outside the store. Every place that turns a
  dimension into a path now runs it through one shared validator that accepts only a well-formed dimension
  id and rejects everything else.
- **The CSLOD packet decoders allocated buffers from counts and lengths supplied by the sender, without
  bounding them.** A very small hostile packet could therefore ask the receiver to reserve an enormous
  amount of memory. Every count and length is now checked against a derived ceiling before anything is
  allocated, at the canonical source (`shared_common`), so the server and the client share one set of
  limits.

The wire format is **unchanged** and the CSLOD protocol version is still **1** -- a 3.0.0-beta-4 server and
an older Chunksmith-Client (or the reverse) still talk to each other.

### Added

- `CsLodBoundsTest` -- unit coverage for the new decode-time bounds.

## [3.0.0-beta-3] - 2026-07-12

Re-run a pregen and it fills in the missing LODs. Generate a world first and turn LOD on later, and the
LODs are no longer stranded -- you do not have to regenerate anything, and you do not have to reprocess
what is already done.

### Changed

- **The CSLOD store is now part of the chunk-skip decision.** When LOD generation is active, Chunksmith
  checks the store as well as the world, per chunk:
  - no chunk -> generate it (the LOD is built on the way past, as before);
  - **chunk on disk but no LOD -> load the chunk (no worldgen) and build the LOD from it**;
  - chunk *and* LOD both present -> skip entirely; no load, no write.

  Previously an already-generated chunk was skipped and never loaded, so the LOD hook never saw it: a
  world pregenerated before LOD was switched on could never get its LODs without regenerating from
  scratch or setting `forceLoadExistingChunks`. Now a plain re-run of the same selection fills the holes.
- **Only the holes are filled.** Deleting part of the CSLOD store and re-running rebuilds exactly the
  missing records and leaves the rest untouched -- the store is not rewritten wholesale.
- `forceLoadExistingChunks: true` is unchanged, and keeps its meaning as the explicit override: reprocess
  every chunk in the selection regardless, even where a LOD already exists.
- **With LOD off, nothing changes.** The skip behaviour is exactly what it has always been.

### Added

- The pregen now reports what it actually did: `generated`, `LOD-only (built from existing chunks)`, and
  `skipped (chunk + LOD present)`, plus the measured cost of the store check.
- `/cslod status` reports the store's **record count**, so it can be compared against the chunk count.

### Performance

- The presence check reads each region file's 8 KB header **once** and holds a 1024-bit bitmap, so a whole
  region's presence costs one sequential read. No records are decoded, and no file is re-opened or
  re-stat-ed per chunk.

## [3.0.0-beta-2] - 2026-07-12

LOD generation turns itself on. Install Chunksmith next to Distant Horizons or Voxy, pregenerate, and
the LODs are there -- no config file to find first.

### Changed

- **`lodEnabled` is now a TRISTATE, `auto` by default** (it was a boolean defaulting to `false`).
  - `auto` -- Chunksmith decides. LOD generation is **ON** when an LOD renderer is present in the JVM
    (Distant Horizons, Voxy, or a Voxy fork), **ON** on a dedicated server, and off otherwise. A
    dedicated server runs no renderer of its own, but its CSLOD store is exactly what Chunksmith-Client
    downloads, so the store is what it is *for*.
  - `true` / `false` -- an explicit operator decision, and it is **never** overridden. `lodEnabled: false`
    keeps LOD off even with Distant Horizons installed.
  - An existing config that already says `"lodEnabled": true` or `"lodEnabled": false` keeps working and
    keeps meaning exactly what it said. Nothing is rewritten behind you.
- **The decision is logged, once, at server start** -- which way it went and why
  (`LOD generation auto-enabled -- detected distanthorizons ...`, or `no LOD renderer detected; LOD
  generation off`). `/cslod status` reports it too. A default nobody can see is a default nobody uses.
- Renderer detection covers Distant Horizons (`distanthorizons`), Voxy (`voxy`) and the Voxy forks -- five
  of the six known forks keep the upstream `voxy` id; `neovoxy` is detected as well. A fork under an id we
  have never seen simply does not trip the auto-on, and `lodEnabled: true` still forces it.

## [3.0.0-beta-1] - 2026-07-12

The LOD feature leaves the 26.x-Fabric prototype and ships on every MC line where a player actually
has something to draw it with.

### Added

- **LOD generation.** Chunksmith can now emit level-of-detail data while it pregenerates, in its own
  neutral format (CSLOD): full block states, per-voxel biomes, and separate sky/block light carried even
  for air. ~5.8 KB per chunk, ~16% slower pregen, zero native dependencies. Off by default (`lodEnabled`).
- **Distant Horizons support -- on every LOD version, singleplayer included.** Chunksmith registers as
  DH's world-generator override and serves it straight from the CSLOD store, so DH's LODs appear for
  pregenerated area without DH generating anything (opt-in: `lodDhOverride`). `/cslod dhpush` replays an
  existing store into DH on demand -- so a world pregenerated long before DH was installed gets its LODs
  after the fact, with no regeneration. This ships on **all eight LOD cells**: Fabric 1.20.1 / 1.21.1 /
  1.21.11 / 26.x, NeoForge 1.21.1 / 1.21.11 / 26.x, and Forge 1.20.1 -- DH publishes a build for every one
  of them. We use DH's PUBLIC API only; no mixin into DH.
- **Voxy support -- where voxy actually exists.** LODs are fed to voxy live during pregen, and an existing
  store can be replayed into voxy at any time with `/cslod inject`. Ships on **Fabric 1.21.11 and Fabric
  26.x**, and only there: voxy is Fabric-only and upstream has never published a 1.20.1 or a 1.21.1 build
  on any loader. On every other cell the voxy seam is simply not compiled in -- Chunksmith never claims a
  renderer it cannot feed.
- **Singleplayer gets LODs with no client mod at all.** In singleplayer the integrated server runs inside
  the client JVM, so Chunksmith hands the player's own DH (and voxy, where it exists) their data
  DIRECTLY -- no Chunksmith-Client, no network. That used to work only on Fabric 26.x; it now works on
  every version and loader where a renderer exists.
- **The LOD server ports to the versions people actually play.** The whole server side -- the CSLOD store,
  the HTTP backchannel (game port + 1, zero config), the authenticated in-band handshake and tokens, the
  in-band fallback transfer, the worldgen hook, and `/cslod` -- now ships on **Fabric 1.20.1, 1.21.1,
  1.21.11 and 26.x**, **NeoForge 1.21.1, 1.21.11 and 26.x**, and **Forge 1.20.1** -- the versions people
  actually run. The remaining versions (1.20.4, 1.20.6, 1.21.4, 1.21.5, 1.21.8, 1.21.10) can carry the
  feature and will get it -- they are simply not in this release.
- The wire protocol is IDENTICAL on every one of them. The format is the disk format is the wire format,
  and it lives in one place -- so any Chunksmith-Client talks to any Chunksmith server.
- `/cslod status` and `/cslod token <player>` on every LOD cell; `/cslod dhpush` on every LOD cell;
  `/cslod inject` on the two cells where voxy exists. `/cslod status` reports only the renderers a cell can
  actually feed -- it says "voxy: no build for this loader/MC" rather than pretending voxy is merely absent.

### Changed

- **Declared conflicts.** Chunksmith's LOD cells now hard-conflict with the other mods that stream LOD
  data into a client's renderer -- `lss` (LOD Server Support), `voxyserver` (Voxy Server), and `lodserver`
  (our own predecessor). Two uncoordinated writers into one LOD database means duplicated downloads and a
  real risk of racing voxy's database-local id allocation. Distant Horizons is deliberately NOT a
  conflict: it is a renderer we feed. (Forge 1.20.1's `mods.toml` has no incompatible-dependency type, so
  there the clash is reported loudly in the log instead.)

### Fixed

- **`pack.mcmeta` on 1.21.10 and 1.21.11.** From MC 1.21.9 the pack-metadata codec validates a mod jar
  TWICE -- once as a resource pack, once as a data pack -- and each pack type has its own threshold above
  which `min_format`/`max_format` become mandatory (64 for resources, 81 for data). The resource format on
  those versions (69 and 75) lands between the two, so no single `pack.mcmeta` can satisfy both, and the
  client logged `Couldn't load chunksmith pack metadata ... missing mandatory fields min_format and
  max_format`. The Fabric and NeoForge cells now ship no `pack.mcmeta` at all (both loaders synthesise
  correct per-type metadata when a mod jar omits it); the Forge cells, where the file is mandatory, use the
  exact-range form with the data-pack format, the only value above both thresholds.
- Build scripts silently ignored all but the first target (`build-fabric.ps1 1.21.8 26.1` built only
  1.21.8), aborted the whole matrix on the first failing cell, and could corrupt each other when run
  concurrently (all cells share `shared_common`). All three fixed; a build lock now prevents overlap.
- **In-band LOD requests no longer trust the client's numbers.** A region count arriving off the wire was
  used to pre-size a list and to slurp every requested region file into memory on the server thread: a
  large but perfectly legitimate request meant hundreds of megabytes and a multi-second stall, and a
  hostile one was a single packet away from an out-of-memory kill. Requests are now bounded, and the
  transfer streams each region a slice at a time off disk instead of buffering it. The client's declared
  LOD radius is clamped as well.
- The NeoForge 26.x manifest declared its Minecraft and NeoForge version requirements under the mod id
  `chunky` (a leftover from the fork's ancestry), so the loader never applied them.
- LOD store logging went to `System.out` instead of the mod's logger.


## [2.2.3] - 2026-07-10

Fixes a hard crash at startup that could hit large modpacks. Chunksmith's five optional worldgen/entity diagnostic mixins are now best-effort (`require = 0`), so another mod that removes or overrides one of their target methods can no longer take the game down at boot. Reported on NeoForge 1.21.1 in a ~400-mod pack.

Chunksmith's core behavior is unchanged - the functional mixins (keep-awake, chunk housekeeping, entity-retention, client housekeeping) stay hard-required, so a genuine problem there still fails loudly.

## 2.2.1 (2026-07-05) -- metadata + build hygiene bugfix

- Issue-tracker URL: every mod manifest now points to the mod_support hub
  (github.com/Kishku7/mod_support/issues), single-sourced + audit-checked via
  scripts/_metadata.py (previously the mod's own disabled Issues tab).
- pack.mcmeta: the 1.21.10 / 1.21.11 cells (Fabric/Forge/NeoForge) now ship the
  supported_formats range form required for pack_format > 64 (were plain int,
  which caused the client to skip the mod resource pack on 1.21.9+).
- Removed the dead oss.sonatype.org snapshots repo and the unused Architectury
  maven repo from all cell build scripts.
- Internal docs folder renamed .docs -> docs (gitignored). README build-script
  references corrected to scripts/build-*.ps1.

## 2.1.3

### Minecraft 26.3-snapshot-2 support

Adds Fabric support for 26.3-snapshot-2. This build covers BOTH 26.3-snapshot-1 and 26.3-snapshot-2,
so snapshot-1 users should upgrade. It is a pure dependency bump: no worldgen or mixin logic changed
(verified against the 26.3-snapshot-1 -> snapshot-2 decompiled source diff -- the snapshot-2 worldgen
refactor does not touch any Chunksmith injection point).

### Packaging + build hygiene

- Every jar now ships a correct per-version `pack.mcmeta` (added the missing Fabric resource metadata;
  corrected the NeoForge `pack_format`).
- The mod and plugin now compile clean under `-Xlint:all` with zero warnings. These are behavior-
  preserving changes only (final classes, explicit numeric casts, a non-deprecated permission API call,
  and justified suppressions for intentional cross-version Bukkit/Paper API use).

## 2.1.2

### Fixed: worldgen entities (mobs, item frames, armor stands, etc.) could fail to save

During large pre-generation runs, entities that spawn as brand-new chunks are generated could,
in some cases, fail to be saved -- in practice, "mobs that just don't persist."

**What was happening.** When Minecraft unloads a freshly generated chunk's entities, it normally
first reads any already-saved entities for that chunk so they can be merged before the new data is
written. Chunksmith skips that read when a chunk has no saved entity data -- a real optimization that
keeps memory and disk under control during big pre-gens. The problem was *how* it decided "is there
saved entity data?": that check ran off the storage thread, against a cache that was never
refreshed, and it ignored writes that were still queued in memory but not yet flushed to disk. So a
chunk that was stored, unloaded, and then re-loaded before its write reached disk could have its
just-saved entities overwritten -- and lost.

**The fix.** The "is there saved entity data?" check now runs on the chunk-storage system's own
thread -- the single thread that owns both the in-memory write queue and the region files -- and it
checks the queued writes AND the on-disk data. It can no longer race the writer, read a half-written
file header, or trust a stale cache. If any saved data exists, or anything is uncertain, Chunksmith
performs the full, safe read-and-merge exactly as vanilla would. Nothing is ever skipped when data
might exist, so no entity can be lost.

This fix is applied across every supported Minecraft version and loader.

### Also in this release

- **Unified version.** All Minecraft lines (1.20.x, 1.21.x, 26.x) and all loaders (Fabric, Forge,
  NeoForge, and the Bukkit/Paper plugin) are now on a single version, 2.1.2, so every supported
  version carries the same set of fixes.
- **26.x loader metadata.** Minecraft version ranges are now closed (a 26.1 build targets 26.1.x
  only, a 26.2 build targets 26.2.x only, and so on) instead of open-ended, so a build can no longer
  claim to support a Minecraft line it was not built and tested against.

---

Earlier releases were published on Modrinth only; this is the first in-repo changelog entry.

