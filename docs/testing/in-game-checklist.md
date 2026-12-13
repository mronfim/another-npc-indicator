# Another NPC Indicator in-game checklist

Use a spare RuneLite profile so changes to existing tags are easy to avoid. If needed, follow [RuneLite’s Jagex Accounts instructions](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts). All gameplay checks are manual. The optional [17-tag clipboard pack](ani-test-tags.json) contains only saved highlights. Nothing has been imported for you.

## Shift-right-click menu

- [ ] Right-click a Goblin without Shift. No ANI entries should appear. Hold Shift and right-click again. With ANI alone, expect **Tag (ANI)** above **Tag-all (ANI)**, both above **Examine**, with the same colored name and combat level.
- [ ] Use **Tag (ANI)**, then **Tag-all (ANI)**. Each changes to its own untag action in the same position. **Edit tag (ANI)** follows the tag actions. Remove one tag and check that the other still applies.
- [ ] Repeat on overlapping NPCs and turn on Better NPC Highlight and NPC Indicators, first separately and then together. Check each NPC has one set of ANI actions, the other plugins keep their entries and the selected action only changes the intended plugin. The order between plugins may vary.

## Quick route

Start without the pack if you want to test creating tags from scratch. Use similar camera positions and the same graphics settings for each performance comparison. Begin with other NPC highlight plugins off.

| Check | NPC and location | What to try | Expected result |
| --- | --- | --- | --- |
| ☐ | [Hans](https://oldschool.runescape.wiki/w/Hans) · Lumbridge Castle courtyard · 3105 | Tag by ID and turn on Tile and True tile in different colors. Watch him walk. | The moving tile follows the model. True tile follows the server position. Both remain aligned when he stops. |
| ☐ | [Cow](https://oldschool.runescape.wiki/w/Cow) · Lumbridge cow fields · 2790 | Use Tag-all. Enable Tile, True tile and both southwest styles. Try a different opacity on each. | A full tile covers the 2×2 footprint. The southwest squares sit on the correct corner. Moving layers draw over their true counterparts. |
| ☐ | [Goblin](https://oldschool.runescape.wiki/w/Free-to-play_Ranged_training) · east and north of Lumbridge Castle | Use Tag-all, teleport away, return and watch replacements spawn. Test with Better NPC Highlight and NPC Indicators enabled separately and then together. | Name highlights return on eligible spawns. ANI keeps its own actions and the original target colors. Other plugins keep their actions. Check ANI alone if outlines overlap. |
| ☐ | [Guard](https://oldschool.runescape.wiki/w/Guard) · Varrock and Falador · [example IDs](https://oldschool.runescape.wiki/w/NPC_IDs) 11911, 11912, 3269 and 3271 | Give Tag-all one color and Tag on a particular ID a different color. Try Un-tag on that ID and then add it back. | The exact ID overrides the name. Removing the ID reveals the broader color. Removing the name tag leaves the exact ID intact. |
| ☐ | One Guard near a fixed landmark | Use Edit tag → ⋯ → Tag this spawn separately. Give that spawn a third color. Hop worlds, teleport away and return. | The saved individual tag takes priority. It should follow the matching spawn and avoid jumping to an unrelated guard. An ambiguous location can leave it waiting. |
| ☐ | [Sand Crab](https://oldschool.runescape.wiki/w/Sand_Crab) · south coast of Hosidius · active 5935, inactive 5936 | Watch a disguised crab become active with only the active ID tagged. | The active form gains its highlight. The disguised form should have no leftover outline. |

### Reproduce the performance concern

1. At the Lumbridge cow field, record a short baseline with only a Cow name tag. Compare the same scene with ANI switched off.
2. Save an individual Guard in Varrock using the steps above. Return to the same cow field so the Guard is outside the loaded area. Keep the Cow appearance and camera unchanged.
3. Compare FPS, visible stutters and sidebar responsiveness over roughly 30 seconds in each state. Repeat once with a busy field. For a clean control, remove only the test spawn tag in the spare profile. Hiding a tag leaves it saved.
4. Record the local time of any hitch. The [follow-up review](performance-review.md) measured zero full scans in both stationary tests. Confirm that the Guard still reattaches after returning and hopping worlds.

## Optional PvM checks

Use encounters you would already be doing. Turn on **ANI test - Waves** if you imported the pack. It starts hidden.

| Check | NPC | What to verify |
| --- | --- | --- |
| ☐ | [Giant Mole](https://oldschool.runescape.wiki/w/Giant_Mole) · beneath Falador Park · 5779 | Compare Outline alone with all eight styles on a 3×3 actor. Check full and southwest footprints, hull, area and clickbox. Highlights should follow it after it relocates. |
| ☐ | [Scurrius](https://oldschool.runescape.wiki/w/Scurrius) and Giant rat · Varrock Sewers · 7221, 7222 and 7223 | Compare the public area with the [private instance](https://oldschool.runescape.wiki/w/Instance). Leave and re-enter. The Scurrius name tag should match both versions. The exact rat tag should apply only to ID 7223. |
| ☐ | [Zulrah](https://oldschool.runescape.wiki/w/Zulrah) · 2042, 2043, 2044 | Start with all IDs, then uncheck one under Highlight IDs. Only that form should lose its highlight. Restore all IDs and verify the change. |
| ☐ | [Yama](https://oldschool.runescape.wiki/w/Yama) · 14176 and 124 | This can be checked in the sidebar. Keep 14176 selected and preview 124. The seated variant should be marked excluded and unhighlighted. Changing the preview should leave the ID selection intact. |
| ☐ | [Tz-Kih and Tz-Kek](https://oldschool.runescape.wiki/w/TzHaar_Fight_Cave) · Fight Cave waves 1–3 | Check repeated spawns, despawns and re-entry. After a defeat or normal exit the highlights should disappear from the scene while the tags remain saved. |
| ☐ | [Jal-Nib and Jal-MejRah](https://oldschool.runescape.wiki/w/Inferno) · Inferno · 7691 and 7692 | Watch multiple same-name actors move and despawn. Compare Outline only with True tile added. Check that old overlays disappear and the next wave gets the correct colors. |
| ☐ | [Fremennik warband archer, seer and berserker](https://oldschool.runescape.wiki/w/Fremennik_warband_berserker) · Fortis Colosseum · 12814, 12815, 12816 | Compare a busy wave with the group shown and hidden. Look for leftover shapes, overlapping colors or frame drops when several models are on screen. |

## Regression checks for the release candidate

- [ ] Tag one Guard using **Edit tag (ANI) → ⋯ → Tag this spawn separately**. Use a distinct color. When it despawns beside a Guard of the same ID, the neighbor should keep its own appearance. Check the original slot on respawn, then teleport away and back and hop worlds.
- [ ] Paste a group name containing a tab between two words. Create it, rename it, export it with a tag, and import into a spare profile. The tab should become a space. A second group with the same normalized name should be rejected.
- [ ] In a spare profile, preview a broad wildcard from another plugin. Review the selected count before confirming. Large imports should show progress. A group with at least 200 tags starts collapsed. Check **Show more**, filtering for a later tag, and the saved order after restart.

## Import, restart and UI checks

- [ ] Copy the entire [JSON file](ani-test-tags.json). Open **Import… → Paste shared highlights… → Preview**. An empty profile should show 17 new tags across five new groups with **Include empty groups** checked. The built-in Ungrouped section is separate.
- [ ] For a partial import, click **Clear selection**, check Cow and Hans in that order, and leave empty groups unchecked. Only **ANI test - Travel** should be created, with Hans above Cow.
- [ ] Import the full pack. On a fresh profile the new groups should appear in this order — Travel, Forms, Instances, Waves, Empty. Waves and Empty start hidden. For a merge, existing local rows keep their positions.
- [ ] Import it again. Identical tags should be skipped. Change Cow’s True tile fill opacity, then preview the same JSON. Only Cow should conflict. Toggle **Differences only** and check that the swatches and percentages match. Test **Keep mine** before explicitly replacing.
- [ ] Reorder two groups and two tags, export all and import into another spare profile. Restart and switch profiles. Verify the order, colors, visibility, selected IDs and separate default settings. Repeat for a single group and a single NPC.
- [ ] In a profile with saved source tags, test **Import… → Better NPC Highlight** and **NPC Indicators** separately. Select only a subset. Verify the originals are unchanged and repeat imports skip identical entries.
- [ ] Expand roughly ten editors. Scroll from the first to the last, then back a few rows. Check that each visible model matches its caption and recent previews reappear promptly. Repeat with previews off and compare sidebar responsiveness and game FPS.
- [ ] Scroll away while a model loads, scroll back and change Yama’s preview ID. Collapse and reopen the group, switch sidebar tabs, then toggle previews off and back on. Check for stale images, stuck loading messages, and changes to saved colors or ID selections.
- [ ] Enter a hex color, switch swatches quickly, collapse the row and reopen it. Verify the right channel saved once and no dialog or preview got stuck. Try New group with the list scrolled down.

**If something fails**, record the exact local time, location, NPC name and ID, active plugins, tag scope, last action, preview setting, approximate number of open editors, and whether the game, the sidebar or both stopped responding. No account details are needed.
