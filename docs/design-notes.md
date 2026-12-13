# Original design notes

These notes record the initial research and proposed milestones. The [user guide](usage.md) describes the current feature set.

[Starter revision](https://github.com/runelite/example-plugin/tree/46e14f2c448fab6cbc599df1015b9631dcf1fc52)

## How Better NPC Highlight works

The Plugin Hub points to `riktenx/better-npc-highlight`. The following observations are from the pinned revision `a6d940e`. [Hub manifest](https://raw.githubusercontent.com/runelite/plugin-hub/master/plugins/better-npc-highlight) · [Reviewed source](https://github.com/riktenx/better-npc-highlight/tree/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight)

| What the player does | What the code does | Design consequence |
| --- | --- | --- |
| Gives an NPC an outline and a true tile | Each style has its own name and ID lists. Within a style, the matcher tries IDs first, then case-insensitive names with wildcard support. Entries can reference a numbered color preset or carry a hex color. [Matcher](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/managers/ConfigTransformManager.java) · [Color handling](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/managers/ColorManager.java) | A player editing one NPC has to find it in multiple settings. Our editor can show the target once, with both layers and their actual colors. |
| Shift-right-clicks an NPC to tag it | The menu writes its name into the configured styles. A preset submenu changes the colors. Another NPC with that name can also match. [Menu actions](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/managers/MenuManager.java) | Make the scope visible at the moment of tagging. |
| Watches a highlighted NPC move or change form | Spawn and change events build a per-NPC style record. Despawn removes it. Scene and minimap overlays draw from that collection. The scene renderer distinguishes tile, true tile, SW tile, SW true tile, hull, filled area, outline and clickbox. [Lifecycle](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/BetterNpcHighlightPlugin.java) · [Scene renderer](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/overlays/BetterNpcHighlightOverlay.java) | Keep event-driven matching. Preserve the distinction between the interpolated tile under a moving model and its tile on the current game tick. |

RuneLite's built-in NPC Indicators already has separate Tag and Tag-All actions and style controls. The opportunity here is being able to open one encounter, see everything highlighted there, edit it in context, and hand that encounter to someone else. [RuneLite NPC Indicators](https://github.com/runelite/runelite/blob/master/runelite-client/src/main/java/net/runelite/client/plugins/npchighlight/NpcIndicatorsPlugin.java)

## The player experience

**Tag during play.** Shift-right-click an NPC and choose **Tag (ANI)** for its ID or **Tag-all (ANI)** for its name. A new tag starts with the styles chosen in plugin settings. The initial default is an outline. Narrow a name tag to specific IDs from the sidebar.

**Manage between fights.** Use a native RuneLite sidebar with search by NPC name, numeric ID or group. Each collapsible group has an enable switch and a Share action. Each highlight row shows its label, target, color swatches and active layers. Selecting the row opens an editor at the same sidebar width. A player can add a rule manually, change its match or styling, duplicate it, move it to another group, or remove it. Disabling a group preserves the enabled state of its individual rules.

For example, a **God Wars Dungeon** group could contain **General Graardor · Outline + True tile** and a second row for a bodyguard's hull. Opening Graardor shows his model alongside the outline and true tile controls, even while the boss is off-screen.

**Share an encounter.** Group exports use versioned JSON. Import previews compare selectors and offer replacement for each conflict. Both plugin migrations use the same preview.

## Implementation decisions

- **Saved data.** Each NPC family keeps its existing RuneLite configuration key. The plugin reads a legacy color as a visible outline and writes the new style settings when the user edits the tag. Exact ID and individual tags have separate keys.
- **Overlapping rules.** A saved individual takes priority over a definition ID, which takes priority over a name. Hiding the winning tag hides that actor’s highlights. Removing it reveals the broader rule.
- **Runtime.** Keep game state on the client thread and Swing controls on the event-dispatch thread. Seed from loaded world views on enable and reapply saved rules when the scene changes or the player teleports. Recheck spawned and transformed NPCs after the tick's update packets. Store individual tags separately from their currently loaded actor so scene unloads preserve the selected color. Each frame only projects and draws matched actors.
- **Drawing.** RuneLite's `HighlightedNpc` supports the six core shapes but shares a color pair and width across them. Its service also selects the first registered highlighter that matches an NPC. Use a plugin-owned overlay for independently colored layers, backed by RuneLite's `ModelOutlineRenderer`, convex hull and tile projection APIs. For both tile positions, distinguish the full footprint from its one-tile southwest corner and project using the actor's world view. [HighlightedNpc](https://github.com/runelite/runelite/blob/master/runelite-client/src/main/java/net/runelite/client/game/npcoverlay/HighlightedNpc.java) · [NpcOverlayService](https://github.com/runelite/runelite/blob/master/runelite-client/src/main/java/net/runelite/client/game/npcoverlay/NpcOverlayService.java) · [Core tile renderer](https://github.com/runelite/runelite/blob/master/runelite-client/src/main/java/net/runelite/client/game/npcoverlay/NpcOverlay.java)

## Delivery order

| Milestone | Acceptance check |
| --- | --- |
| 1. One complete path through the plugin | Give the starter its plugin identity. Shift-right-click to highlight all NPCs with one exact name, edit the outline color in the sidebar, and see the change immediately. The rule survives a restart. |
| 2. Targeting and drawing | Target a live actor or its family and look up families by name or ID in the sidebar. Extend the style editor with tile, true tile, SW tile, SW true tile and hull. Test a moving multi-tile NPC, two same-name NPCs with different IDs, a transformation, a reused NPC index and an instanced area. |
| 3. Groups and sharing | Create two encounter groups, toggle and reorder them, and resolve overlapping styles predictably. Export one group, import into a fresh profile, and compare the result. Cover duplicate, malformed and unsupported-version imports and preserve existing groups on failure. |
| 4. Import from other NPC plugins | Read saved highlights from **Better NPC Highlight** and RuneLite’s **NPC Indicators** in the active profile. Preview NPC names, IDs and patterns, styles, and resolved border and fill colors. Flag unsupported styles or matches that would broaden the target. Skip identical entries, keep existing tags on a conflict by default, and let the user choose what to import. Test repeat imports and verify that both source plugins retain their original settings. [Better NPC Highlight configuration](https://github.com/riktenx/better-npc-highlight/blob/a6d940ef3431902f808229c235e3a0ceb353d65f/src/main/java/com/betternpchighlight/BetterNpcHighlightConfig.java) · [NPC Indicators](https://github.com/runelite/runelite/blob/master/runelite-client/src/main/java/net/runelite/client/plugins/npchighlight/NpcIndicatorsPlugin.java) |
| 5. Broader Better NPC Highlight parity | Add dashed and corner borders, feathering, labels and minimap display. Track dead-NPC filters, render distance, draw-beneath, Slayer highlighting, respawn timers, entity hiding and animated colors as separate follow-ups. |

**Plugin Hub review consideration.** RuneLite flags new plugins whose entire functionality depends on player-provided IDs. The sidebar accepts names and IDs alongside in-game tagging. Review this workflow before targeting a public release. [RuneLite's rejected features guidance](https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features) · [Plugin Hub developer guide](https://github.com/runelite/plugin-hub#creating-new-plugins)
