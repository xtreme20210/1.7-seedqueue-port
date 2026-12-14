# SeedQueue 1.16.1 → 1.7.10 port analysis

Sources: `references/seedqueue` (SeedQueue 1.8.2, Fabric, yarn 1.16.1, ~8.2k LOC, 45 mixins) and
`references/1.7.10` (decompiled 1.7.10 in **Legacy Fabric yarn** names: mix of named + `class_/field_/method_`).

## Verdict

**Medium-hard, but very doable.** The core idea (run extra `IntegratedServer`s in the background,
pause them with `wait()/notify()`, hand one to the client on reset) maps onto 1.7.10 *more simply*
than 1.16 because 1.7.10's server startup is small and fully synchronous. The hard part moves:

- 1.16 work that disappears: executor wrapping, datapack/registry/resource-manager reuse, chunk
  status tracker, authlib lazy-init dance, ~20 `startIntegratedServer` wraps.
- New 1.7.10 work: 1.7.10 world gen was never written for multiple threads. Shared mutable static
  and singleton state must be made thread-local or locked, or worlds will **crash**
  ("Already decorating!!") or **generate differently** from a normal single-world reset.
- Biggest scope cut: **no WorldPreview on 1.7.10**, so the wall can only show the
  "chunkmap-only" style (progress map + % + seed), which SeedQueue already supports as a mode.
  A live preview would be a separate large project.
- UI layer (wall, config, keybinds, sounds, lang, toasts) must be rewritten against
  LWJGL2/fixed-function GL/1.7.10 GUI. Logic carries over; rendering/input code does not.

Rough size: ~3–4k LOC of new/rewritten code. Core queue + sync fixes are the critical path.

## How 1.16 SeedQueue works (what we must reproduce)

1. After the first Atum world is created, `SeedQueue.start()` launches `SeedQueueThread`.
2. That thread runs Atum's create-world flow (`new AtumCreateWorldScreen(null).init(...)`) **off the render
   thread**. Mixins on `MinecraftClient.startIntegratedServer` detect `SeedQueue.inQueue()` and, instead of
   joining, build the server, skip disconnect/GC/screens/join, and `SeedQueue.add(new SeedQueueEntry(server, ...))`.
3. Server thread pauses itself (`synchronized wait()`) at: spawn setup, each `prepareStartRegion` step
   (max-gen-% / scheduled pause), and right after `loading = true` in `runServer` (fully ready).
   `SeedQueueThread` balances how many are unpaused (`maxConcurrently`, `_onWall`) via `schedulePause/unpause`.
4. On reset, `AtumMixin` opens the wall or calls `SeedQueue.playEntry()`, which calls `createWorld(...)` with
   `currentEntry` set; mixins swap in the pre-built server/session/etc., skip starting a thread, then `entry.load()` unpauses it.
5. Discard = WorldPreview kill / fast_reset / set `running=false`, then unpause.
6. Parity/sync mixins: per-server entity ID counter, atomic ScheduledTick ids, ThreadLocal ravine array,
   synchronized surface builders / weighted providers / direction transforms.

## 1.7.10 server lifecycle (the mapping)

`MinecraftClient.startIntegratedServer(worldName, levelName, LevelInfo)` (client/MinecraftClient.java:1570):
`connect(null)` → `System.gc()` → `createSaveHandler` + write level.dat → `new IntegratedServer(...)` →
`startServerThread()` → `isIntegratedServerRunning = true` → busy-wait `while(!server.isLoading()) sleep(200)` →
`bindLocal()` + login packets.

Server thread `MinecraftServer.run()` → `IntegratedServer.setupServer()` (keypair gen) → `setupWorld(...)`
(creates 3 `ServerWorld`s; overworld ctor does spawn search) → `prepareWorlds()` = generate 625 chunks
(-192..192 step 16, **x-outer/z-inner, not center-out**, loop exits if `!isRunning()`) → tick loop; first
iteration ticks once then `this.loading = true` (PUTFIELD runs **every** iteration — mapping name is misleading,
it means "in run loop").

Name gotchas in this mapping: `MinecraftServer.setupWorld()` (no args) = **server tick** wrapper;
`IntegratedServer.setupWorld()` = integrated tick (pause logic); `isLoading()` = serverIsInRunLoop;
`shouldResetWorld` = worldIsBeingDeleted; `method_2980()` = deleteWorldAndStopServer;
thread class = `class_739`; `logProgress` = outputPercentRemaining.

### Port plan for the queue core

- **Create in queue:** `@Inject(HEAD, cancellable)` on `startIntegratedServer`: if `SeedQueue.inQueue()`, run our
  own ~15-line copy (save handler + level.dat, `new IntegratedServer`, create `SeedQueueEntry`, *then*
  `startServerThread()`) and cancel. Creating the entry before the thread starts removes the 1.16
  `CompletableFuture` handshake. No `connect(null)`, no `System.gc()`, no `client.server` write.
- **Play entry:** let vanilla `startIntegratedServer` run (keeps Atum/IGT hooks working) with:
  `WrapOperation` on `new IntegratedServer` → return entry server; `WrapWithCondition` skip `startServerThread`;
  after the `server` PUTFIELD → set `MinecraftServer.instance`, reset thread priority, `entry.load()`;
  shorten the `Thread.sleep(200L)` wait when playing an entry (saves up to 200 ms per reset).
- **Pause points:** (a) in `prepareWorlds` loop at `getOrGenerateChunk` INVOKE (also increments our per-server
  progress counter + chunk grid for the chunkmap); (b) `WrapOperation` on `loading` PUTFIELD in `run()`, only on
  the first false→true transition. Spawn-search pause optional.
- **Discard:** set `shouldResetWorld = true` (makes `stopServer()` skip all saving/closing) + `stopRunning()` + unpause.
- **Thread capture:** `@Inject(HEAD)` on `MinecraftServer.run()` stores `Thread.currentThread()` (1.7.10 doesn't keep it)
  for priority/name changes and a thread→server map.
- **IntegratedServer tick (`setupWorld()`):** for in-queue servers, force `paused=false`. Otherwise a paused client
  makes the background server run "Saving and pausing game..." and write all chunks. Also skip view-distance sync.
- **Progress:** no `WorldGenerationProgressTracker` in 1.7.10; replace with our own counter (done/625) + 25×25
  boolean grid drawn as a simple chunkmap.

## 1.7.10 hazards that will actually break things (priority order)

### Critical: crash or broken gameplay
1. **`MinecraftServer.instance` static** (set in ctor, `getServer()` used ~100×). Each queued server would overwrite it,
   so **nether portals (`Entity.teleportToDimension`), all commands, skulls, command blocks** would hit the wrong server.
   Fix: skip the PUTSTATIC when in queue; set it on play; make `getServer()` return the calling server thread's own
   server (thread map) and otherwise fall back to the static.
2. **`BiomeDecorator.method_3848`** throws `RuntimeException("Already decorating!!")` when two threads decorate the same
   biome (decorator is a per-biome singleton holding world/random/chunk x,z). Decoration also uses shared feature
   instances: per-biome `BigTreeFeature` (fully stateful), static `Biome.DOUBLE_PLANT_FEATURE` (type set per call),
   static `ForestBiome` birch/dark-oak features. Fix v1: one global lock around the `biome.decorate(...)` call in
   `SurfaceChunkGenerator` populate (also End). v2 if profiling shows contention: per-decorator lock plus a lock for
   static features.
3. **`IntArrayCache` (IntCache) fully static, unsynchronized**, used by every biome `Layer`. Concurrent use corrupts biome
   arrays (wrong biomes or AIOOBE). Fix: `@Overwrite` its static methods to delegate to a `ThreadLocal` instance.
4. **`FallingBlock.instantFall` static** toggled by Surface/Nether/End populate. Cross-thread races make (a) the
   *played* world's sand/gravel insta-drop instead of falling, and (b) background gen spawn falling-sand entities and
   change terrain. Fix: ThreadLocal via redirecting all GET/PUTSTATIC (FallingBlock, DragonEggBlock, 3 generators).
5. **`ScheduledTick.entries` static `long++`**: duplicate ids across threads make TreeSet/HashSet sizes differ, and
   `ServerWorld` throws "TickNextTick list out of synch" (crash). Fix: AtomicLong (same as 1.16 mixin).
6. **Region file global state**: `client.connect(null)` → `currentSave.clearAll()` → `RegionIo.clearRegionFormats()` closes
   **every** open region file, including background servers'. 1.7.10 also tries a disk load (opening/creating .mca
   files) before generating every chunk. Fix (also an optimization, = 1.16 `skipGettingNbtInQueue`): skip
   `ServerChunkProvider.loadChunk` disk read while in queue.

### High: worlds generate differently than a normal reset
7. **`FlowingFluidBlock` instance scratch fields** (`neighborSourceBlocks`, `field_290` bool[4], `field_291` int[4]) on the
   block singleton. Used during gen (`SpringFeature` sets `world.immediateUpdates` and ticks liquids inline) and by the
   played world. Races change water/lava flow. Fix: ThreadLocal via field redirects.
8. **`StrongholdPieces` statics** (`POSSIBLE_PIECES`, `ACTIVE_PIECE_TYPE`, `TOTAL_WEIGHT`, block randomizer `method_21()`):
   stronghold layout/bricks race. Fix: global lock around stronghold Start construction and stronghold piece generation.
   This matters for speedruns.
9. **`MesaBiome` lazily caches noise/bands keyed on `world.getSeed()`** (same issue as 1.16 `BiomeMixin`): two seeds thrash
   or tear. Fix: synchronize its surface method (`method_6420` override) on the biome.
10. **`Entity.entityCount` static `int++`** (client particles are Entities too): possible duplicate IDs. Fix: per-server
    AtomicInteger like 1.16 `EntityMixin` (client-side entities use the current server's counter).

### Medium / low (note, fix if cheap)
- `RedstoneWireBlock` instance state (`wiresGivePower` + update set) is touched via `onBlockAdded` during jungle-temple gen. Synchronize on the block.
- `RedstoneTorchBlock.turnOffEntries` static HashMap keyed by World. Swap in a ConcurrentHashMap. (Also leaks discarded worlds; consider a WeakHashMap.)
- `RandomVectorGenerator.field_3660` static Vec3d mutated by mob wander AI (only in the single tick background servers run).
- `LeavesBlock.neighborBlockDecayInfo`: only random ticks use it, and background worlds have no players, so it's low risk.
- `Block` bounding-box fields mutated by `setBoundingBox...` (vanilla already races client vs. server). Ignore.
- `FileIoThread.INSTANCE` is global; `ServerWorld.close()` → `waitUntilComplete()` waits for *all* worlds' IO. Discard skips close, so this is fine.
- `BigTreeFeature` height state carries over between calls (vanilla history-dependence). Not fixable for "parity"; ignore.
- Background servers' constructors do disk/CPU work on the SQ thread: `UserCache` (reads usercache.json), Yggdrasil
  services, `CommandManager`, RSA keypair (server thread). Share UserCache/auth objects across queued servers if profiling shows cost.

### Client side
- Wall at `world == null && screen != null` → vanilla caps FPS at 30 (`getMaxFramerate`). Override to `wallFPS`.
- `Thread.yield()` in `runGameLoop` (skip on wall); `Display.sync` used for limiting.
- `setScreen` off-thread = disaster; Atum's create-world screen must not call `setScreen`/`Keyboard.enableRepeatEvents`
  when on the SQ thread (same as 1.16 `CreateWorldScreenMixin`).
- `MusicTracker` tick, `soundManager.stopAll()` in `connect()`: same treatment as 1.16.
- Inject client-task runner into `runGameLoop`; `SeedQueue.stop()` on `MinecraftClient.stop()`/crash.

## Rewrite matrix (1.16 file → 1.7.10 status)

| Area | Status |
|---|---|
| `SeedQueue`, `SeedQueueThread`, `SeedQueueEntry`, `SQMinecraftServer` pause logic | **Port mostly as-is** (drop resourceManager/auth/dimension tracker fields) |
| `SeedQueueExecutorWrapper`, `UtilAccessor` | **Delete** (1.7.10 has no worker executor; gen is on the server thread) |
| `MinecraftClientMixin` (675 lines) | **Rewrite**, roughly 150 lines (see plan above) |
| `MinecraftServerMixin`, `IntegratedServerMixin` | Rewrite for new targets; same logic |
| `WorldGenerationProgress*Mixin`, chunk map render | Replace with own counter + chunkmap |
| sync/parity mixins (Biome, Ravine, DirectionTransformation, WeightedBlockStateProvider) | **Drop**. Ravine array is per-generator in 1.7.10. Replace with list above |
| `compat/worldpreview`, `compat/sodium`, `SeedQueuePreviewFrameBuffer/Properties`, `WorldRendererMixin`s | **Drop** (no 1.7.10 equivalents) |
| standardsettings / state-output / fast_reset / hermes compat | Only if 1.7.10 versions exist; state-output is likely worth it for wall macros |
| `SeedQueueWallScreen` (1062), `SeedQueuePreview`, `Layout`, `LockTexture`, `AnimatedTexture` | **Rewrite rendering** (GL11 + Tessellator + LWJGL2 Mouse/Keyboard); keep layout/lock/reset logic |
| `SeedQueueConfig` (SpeedrunAPI) | SpeedrunAPI is 1.16-only. Use own JSON config + simple 1.7.10 options screen |
| Keybindings (`SeedQueueMultiKeyBinding`, GLFW) | Rewrite for LWJGL2 key codes |
| Toasts (crash/benchmark) | No toasts in 1.7.10. Use chat message / log / small overlay |
| `MemoryWarningScreen`, debug HUD lines, profiler, watchdog, system info | Easy ports |
| Resources | `lang/*.json` → `.lang` (key=value); `sounds.json` needs `"category"`; textures unchanged |

## Build setup
Legacy Fabric: `legacy-looming` (or fabric-loom with Legacy Fabric intermediary/yarn for 1.7.10), Java 8, Fabric
Loader ≥0.15 (bundles MixinExtras). The decompiled names here should match Legacy Fabric yarn, so mixin targets can
use these names directly.

## Atum integration (Atum 4.1.1+1.7.10, `references/atum-1.7.10`)

1.7.10 Atum is ~900 lines with only static flags, no API. The 1.16 hook points map as follows:

| 1.16 SeedQueue hook | 1.7.10 equivalent |
|---|---|
| `Atum.isRunning()` | `Atum.isRunning` static field |
| `Atum.createNewWorld()` opens `AtumCreateWorldScreen` → `AtumMixin` swaps in wall/playEntry | Reset = `connect(null)` + `setScreen(new TitleScreen())`; `TitleScreenMixin.init` handler (if `isRunning && loopPrevent2`) sets `loopPrevent2=false` and opens `new CreateWorldScreen(this)`. **MixinSquared** `@TargetHandler(TitleScreenMixin, "init")` + WrapOperation on that `setScreen` call → open wall / `playEntry()` |
| `Atum.stopRunning()` inject | No method: `isRunning=false` is set in `SettingsScreenMixin` ("Stop Resets & Quit") and `DeathScreenMixin`. Poll in client tick: `if active && !Atum.isRunning → SeedQueue.stop()` |
| SQ thread: `new AtumCreateWorldScreen(null).init(client,0,0)` | `new CreateWorldScreen(null).init(client,0,0)`; Atum's `init` TAIL → merged `createLevel()` (seed, `rsgAttempts++`, names "Random Speedrun #N", `saveProperties()`) → `client.startIntegratedServer(...)` → our HEAD intercept |
| `AttemptTracker` benchmark counter | None. Benchmark naming would need a custom tweak (low priority) |
| Atum `KeyboardMixin` hotkey disabled on wall | Atum `hotkey.MinecraftClientMixin.atum_tick` (client tick HEAD). Disable via MixinSquared while on wall |

Side effects in 1.7.10 Atum that background servers would trigger and that must be guarded:
- `hotkey.MinecraftClientMixin.atum_trackPreWorldGen` (startIntegratedServer HEAD) sets `hotkeyState=PRE_WORLDGEN`, and
  `hotkey.MinecraftServerMixin.trackWorldGenStart` (prepareWorlds) sets `WORLD_GEN`. The reset hotkey only fires in
  INSIDE_WORLD/POST_WORLDGEN/OUTSIDE_WORLD, so every queued world creation would **disable the reset key** until the next
  position packet. Cancel both handlers (MixinSquared) when in queue / for queued servers.
- `createLevel()` calls `client.setScreen(null)` first, which must be blocked off-thread: cancel `setScreen` HEAD when `SeedQueue.inQueue()`.
- Vanilla `CreateWorldScreen.init` calls `Keyboard.enableRepeatEvents(true)`; skip in queue.
- `loopPrevent2=true` is set in the `ServerPlayerEntity` ctor, which only runs on player join, so background servers never set it.
- `startIntegratedServer` ends with `setScreen(null)` → TitleScreen (loopPrevent2 already false) → `OUTSIDE_WORLD`, then
  `POST_WORLDGEN` before `bindLocal`. This sequence is unchanged when playing an entry.

Toolchain verified: Gradle 8.7, fabric-loom + legacy-looming 1.6-SNAPSHOT, yarn `1.7.10+build.458`, loader 0.15.11,
JDK 21 for Gradle (release 8), JDK 8 available at `C:\Program Files\Eclipse Adoptium\jdk-8.0.512.9-hotspot` for running.

## Open questions (need answers before/while building)
1. ~~Atum for 1.7.10~~ (answered, see above).
2. Other 1.7.10 mods to stay compatible with (SpeedRunIGT, state-output, fast reset, standard settings)?
3. Is a chunkmap-only wall acceptable for v1, or is a live world preview required? (The preview is roughly as big as the whole rest of the port.)
4. Target loader/toolchain versions (Legacy Fabric loader + yarn build) used in the user's instance.

## Suggested build order
1. Gradle/Legacy Fabric skeleton that launches 1.7.10 with an empty mixin.
2. Sync/parity mixins (hazards 1–10). These are testable on their own: generate the same seed N times concurrently
   and compare region files to a single-threaded baseline.
3. Queue core: create-in-queue, pause/unpause, discard, play-entry, `MinecraftServer.instance` handling. No wall yet
   (`maxConcurrently` background mode works without a UI).
4. Atum integration (reset → play next entry).
5. Wall screen (chunkmap mode), keybinds, lock/reset/benchmark, sounds/lang/config.
6. Debug/profiler/watchdog, memory warning, polish, compat.

---

## Build status (2026-12-13)

Background (no-wall) mode works end to end with Atum 4.1.1+1.7.10. `./gradlew runAutotest` in `port/` plays the first
world, resets 10 times through Atum's hotkey path, then stops Atum. It checks that `MinecraftServer.getServer()` is the
played server and Atum's hotkey state is INSIDE_WORLD, and that the queue clears. Last run: PASSED, resets 107–535 ms,
no save errors, no "Can't keep up", no exceptions.

Bugs found only by running it (all fixed):
- **Session lock theft** — vanilla `startIntegratedServer` creates a client-side SaveHandler, which rewrites
  `session.lock`. A queued server already holds the lock, so every chunk save of the played world failed
  ("The save is being accessed from another location"). Fix: reuse the queued server's own save handler.
- **Tick catch-up on join** — time spent paused counted as lag, so the server ran up to 40 catch-up ticks (2 s) the
  moment the player joined. Fix: the run loop's `getTimeMillis()` excludes paused time.
- **Region files closed mid-save** — `connect(null)` closes all region files while the stopping server still saves
  ("Stream Closed"). Vanilla hides the race behind `System.gc()`, which SeedQueue skips. Fix: skip the client's
  `clearAll()` while SeedQueue is active; `ServerWorld.close()` closes them after waiting for the IO thread.
- `ServerWorld.server` is null while the World constructor finds the spawn point → fall back to the thread's server.
- `@Environment(SERVER)` methods (`MinecraftServer.isStopped`, `Snooper.cancel`) are stripped from the client jar and
  compile fine but crash at runtime. Use shadows/accessors instead.
- Vanilla 1.7.10 waits forever in `startIntegratedServer` if the server dies while loading (autotest fails fast instead).

Not done yet: config screen, F3 lines, deleting discarded world folders and the memory check. The Wall has
been ported since; see the Wall section below.

### Determinism test (2026-12-13)

`./gradlew runDeterminism` in `port/` generates 6 fixed seeds through SeedQueue in six rounds:
- one warm-up round and one baseline round, one world at a time;
- two rounds with all 6 generating at once;
- two "busy" rounds: all 6 at once while the played world's player is teleported across new terrain every tick.

It fingerprints every spawn-area chunk at the end of `prepareWorlds` (blocks + metadata, biomes, entities, block
entities). Result: **every concurrent and busy round is identical to the baseline**, for all seeds and all chunks.

- **Vanilla history effect (not a SeedQueue bug):** `BigTreeFeature` (one instance per biome, kept for the session)
  only picks `maxHeight` while it is 0 and afterwards only lowers it. So big oaks, and through them whole regions
  (lakes, vines, animals), depend on worlds generated earlier in the session. The first jungle of the session (seed 1)
  generated 67 chunks differently from every later generation of the same seed. Plain Atum has the same behaviour.
  The test treats round 1 as a warm-up and only reports it. The state is only touched inside decoration, which
  `DECORATION_LOCK` serializes, so it isn't a data race. Concurrency can change which world inherits which leftover
  value, but the value only shrinks and settles after a few worlds.
- **Negative control:** `-PsharedIntCache=true` restores vanilla's shared IntCache. The first concurrent round crashes
  immediately ("Invalid Biome id"), so the test does exercise real races. Silent-difference detection is shown by the
  warm-up case above.
- Run the tests in the background with an outer `timeout`; don't use the game window during a run.

## Wall Screen (2026-12-13)

Ported from 1.16 `SeedQueueWallScreen`, always in **chunkmap mode** (there is no WorldPreview on 1.7.10). Each instance
shows its 25x25 spawn-area chunk map filling in column by column, plus the progress percentage while generating.

- **Ported 1:1:** layout (default grid and `assets/seedqueue/wall/custom_layout.json`, same format, framebuffer
  pixels); main, locked and preparing groups; `replaceLockedInstances`; `mainFillOrder`; play, lock, reset, reset
  all/row/column, focus reset, play next lock, reset last lock, schedule join/all with the 95% warning; reset
  cooldown; `bypassWall`; `smartSwitch`; benchmark; open/bypass/lock/reset sounds (sound packs can fill the empty
  events); custom `background`/`overlay`/`instance_background`/`instance_overlay`/`lock` textures.
- **Different from 1.16:**
  - Keybinds are vanilla key bindings in a "SeedQueue Wall" category of the Controls screen (keys or mouse buttons).
    1.16's secondary/blocking key combos are not ported.
  - The defaults E (reset) and T (reset all) show as conflicting with inventory/chat in Controls. That is harmless,
    since the Wall only exists outside a world.
  - The benchmark result is drawn on the Wall (no toasts in 1.7.10).
  - Animated (`.mcmeta`) textures and multiple weighted lock textures are not supported; textures draw static.
- **Mod assets:** Legacy Fabric Loader does not load mod assets without Legacy Fabric API. `SeedQueueResourcePack`
  serves `assets/seedqueue` from the jar, so the mod works without that dependency.
- **Bug found by the Wall test:** `SeedQueueThread` checked "did Atum create a world" by comparing queue sizes. On
  the Wall, resets on the client thread shrink the queue at the same time, which crashed the thread. Replaced with
  a direct signal from `SeedQueue#createQueuedServer`.
- **`./gradlew runWallTest`** drives the Wall through `onKey`/`onMouse`, the same entry points as real input. It
  opens the Wall via Atum's reset and checks lock (L), reset (E), reset all (T, locked one kept), play via mouse
  click, reset back to the Wall, a 30-reset benchmark, and quit (Esc) stopping SeedQueue. Screenshots go to
  `run-autotest/screenshots`. Last run: PASSED, no exceptions.

### Biome surface block race (found 2026-12-13, fixed)

The re-run of the determinism test after the Wall work found 1 differing chunk (Extreme Hills: stone ↔ grass/dirt)
in 1 of 4 concurrent rounds. Extreme Hills, Shattered Savanna and Taiga build their surface by writing the
biome's shared `field_7204/7205/7206` (top block, top meta, filler block) per column, then running the shared
`Biome.method_6426`. Cave and ravine carvers also read the top block. Biomes are singletons, so concurrent worlds
overwrite each other's values. Mesa only reads these fields, so it is unaffected (its seed cache was already locked).

**Fix:** `BiomeMixin` gives every thread its own copy of the three values, starting from the constructor values.
Writes in the three surface builders and reads in `method_6426` and both carvers are redirected to it. Each world
generates on its own server thread, so each world sees exactly the single-threaded vanilla values, with no locking.

**Verification:** the determinism test only hits this race rarely (the control hit it in 1 of 8 rounds), so
`./gradlew runSurfaceTest` stress-tests it directly. It builds 3000 synthetic chunks with every variant of the three
biomes, first single-threaded as the reference, then on 8 threads at once, for 3 rounds. With
`-PsharedSurfaceBlocks=true` (vanilla behaviour): 80–130 chunks wrong every round. With the fix: 0/9000.
