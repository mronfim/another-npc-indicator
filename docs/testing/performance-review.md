# Another NPC Indicator performance and stability review

December 13, 2026 · Windows · Baseline on RuneLite 1.13.9, release checks on 1.13.10

The current build removes the repeated scene scans found in the initial review, updates affected sidebar rows individually and limits preview work to models in view. The earlier freeze remains unattributed. Use the [manual test checklist](in-game-checklist.md) for in-game confirmation.

## Findings by priority

### 1. Waiting for a saved spawn

Previously, a single absent tag caused full NPC scans every fifth tick and whenever unrelated NPCs spawned or changed. [SpawnTracker](../../src/main/java/com/anothernpcindicator/SpawnTracker.java#L144) now tracks candidates by base definition and resolves changes after the full update arrives. A periodic retry only compares loaded candidates with waiting tags for their definition. [The tick handler](../../src/main/java/com/anothernpcindicator/AnotherNpcIndicatorPlugin.java#L448) still reseeds from the scene after relocation or world-view changes, including travel where no fresh spawn events arrive.

| Simulated workload, 50 stationary ticks | Baseline full NPC iterations | After |
| --- | ---: | ---: |
| One saved spawn outside the loaded scene, no events | 10 | 0 |
| Same absent spawn, unrelated NPC appears and despawns each tick | 50 | 0 |

The [regression test](../../src/test/java/com/anothernpcindicator/AnotherNpcIndicatorPluginTest.java#L892) checks for zero top-level NPC iterator requests after loading the profile. The tests also cover an individual tag on a teleport round trip, changed actor slots, hopping, ambiguity, plane changes and delayed reattachment when a candidate walks back into range. These tests measure matching behavior with simulated events.

### 2. Updating an existing sidebar row

[Sidebar updates](../../src/main/java/com/anothernpcindicator/HighlightsPanel.java#L376) compare snapshots and refresh only affected visible rows when the layout is unchanged. Changes to grouping, membership, order, filters or profile can still rebuild the list. [Appearance edits](../../src/main/java/com/anothernpcindicator/AnotherNpcIndicatorPlugin.java#L1313) reuse the live rule, and queued panel updates keep the newest snapshot. A hidden sidebar defers rendering and releases its previews.

| 500 tags, median across nine samples | Baseline refresh A / B | Updated refresh A / B | Updated one-tag visibility edit A / B |
| --- | ---: | ---: | ---: |
| Editors closed | 13.64 / 13.68 ms | 0.04 / 0.04 ms | 0.10 / 0.18 ms |
| Ten editors open | 22.93 / 23.38 ms | 0.09 / 0.09 ms | 1.02 / 0.91 ms |

The refresh columns repeat the same data. The edit test alternates two snapshots differing in the visibility of one tag, with that tag open in the ten-editor case. Before this change every refresh rebuilt the list. With ten editors open, the slowest single edit in the two follow-up runs took 1.92 ms. Previews were disabled throughout.

#### Baseline by collection size

| Saved tags | Open editors | Median rebuild times, runs A / B | Largest sample across the two runs |
| ---: | ---: | ---: | ---: |
| 25 | 0 | 1.05 / 1.48 ms | 2.38 ms |
| 100 | 0 | 3.31 / 3.35 ms | 4.58 ms |
| 250 | 0 | 6.65 / 6.83 ms | 7.68 ms |
| 500 | 0 | 13.64 / 13.68 ms | 15.68 ms |
| 500 | 10 | 22.93 / 23.38 ms | 33.25 ms |

The two measurements for 100 tags refer to the warmed run before opening the ten editors. A subsequent pass with 100 tags and those ten editors still open took 8.43 / 8.78 ms median.

### 3. Preview work with multiple editors open

[The sidebar](../../src/main/java/com/anothernpcindicator/HighlightsPanel.java#L1255) requests a model when its preview enters the scroll area. It keeps the four most recently viewed completed scenes outside that area. Leaving the viewport cancels pending work. Collapsing an editor, disabling previews, switching profiles or leaving the sidebar releases the affected scenes. A preview can still display an NPC that is far from the player.

[The preview queue](../../src/main/java/com/anothernpcindicator/AnotherNpcIndicatorPlugin.java#L780) limits work across all editors. Each client tick permits one batch of up to 128 definitions for the name index or one model attempt. Exact ID and individual tags can look up their definition without building the name index. Missing assets still get up to 24 attempts at least 250 ms apart. Other visible previews can proceed during that wait.

RuneLite model access and copying stay on the client thread. [A background worker](../../src/main/java/com/anothernpcindicator/NpcModelPreview.java#L174) converts copied colors, projects the mesh and builds the outlines. Editing colors or thickness reuses that scene. The time for a single model still depends on the model and asset cache.

| Automated scenario | Observed work |
| --- | --- |
| Ten expanded editors in a 242 × 420 sidebar with one model visible | One initial request |
| Scroll from the first editor to the tenth within one Swing event | One additional request for the tenth model |
| Six completed models visited with one visible at a time | The visible scene and four recent scenes retained |
| Ten queued name previews with 256 definitions | 128 index lookups per client tick for two ticks |

The [sidebar tests](../../src/test/java/com/anothernpcindicator/HighlightsPanelTest.java#L876) use Swing layout and a mocked plugin. The [queue tests](../../src/test/java/com/anothernpcindicator/AnotherNpcIndicatorPluginTest.java#L347) use simulated client ticks. These counts cover preview requests only. Compare the same ten open editors with previews enabled and disabled in RuneLite to check responsiveness.

### 4. Measure overlap before changing the renderer

[NameOutlineOverlay](../../src/main/java/com/anothernpcindicator/NameOutlineOverlay.java#L48) traverses matched actors once for each of eight styles to preserve global layer order. Area and Hull both request the convex hull when combined. Clickbox and Outline also use model data. The overlay already avoids a full scene search every frame.

**Recommendation** — Compare the same busy scene with ANI disabled, Outline only, then layered tiles and shapes. Check other indicator plugins separately. If geometry is costly, share the hull within a single frame and skip inactive styles. Keep true tiles below moving tiles and southwest markers above their full tiles.

## Release regression checks

A simulated pair of same-definition Guards reproduced an individual highlight transferring to the wrong actor. After the fix, a witnessed despawn reserves the last slot in the current scene. The adjacent Guard retained its own appearance and the original slot regained the tag. Separate tests cover settings reloads, teleporting and hopping to a new slot.

A pasted tab in a group name now round-trips as a space. Older group names that would collide after normalization receive distinct labels while preserving membership.

A synthetic wildcard matched 4,000 names in one group. The original implementation requested 4,000 writes in one call. The new version used 125 calls of 32 tags each. The initial Swing `showRules` call for that group took 212.24 and 245.29 ms when expanded in the baseline, then 2.55 and 3.35 ms when initially collapsed in the revised version. The UI now creates the first 200 rows on expansion, with more available on request. These are headless measurements with previews disabled and storage mocked. They exclude actual save latency, layout and painting.

## Earlier freeze and color picker

An earlier version could update a missing swatch after its picker closed. The [current callback](../../src/main/java/com/anothernpcindicator/HighlightsPanel.java#L1173) checks which picker is active before updating the UI. The cause of the earlier client freeze remains unknown.

If the client stalls again, record the exact local time, NPC, scene, last action, preview setting, number of open editors and whether the game, sidebar or both stopped responding. A thread dump taken during a repeated stall would be more informative than startup logs.

## Measurement boundaries

Two baseline and two follow-up Gradle test runs used the RuneLite Swing theme, synthetic two-style tags in five expanded groups, mocked plugin services, previews disabled and no live game input. Each operation had three warmups and nine timed samples after initial JVM warmup. The sidebar timing covers the synchronous `showRules` call on the Swing event thread. It excludes layout, painting, disk and network activity, game rendering, real mesh loads and configuration persistence.

With 500 tags and a 93,121-character share, median JSON encoding took 1.07 / 0.94 ms, decoding took 1.14 / 1.23 ms, and constructing the review panel from an existing plan took 0.66 / 0.71 ms. Fuzzy search over 12,001 synthetic names took 7.18 / 5.86 ms on a separate test thread. These measurements do not cover the client-thread writes needed to commit a large import. No live FPS or real game latency was measured.
