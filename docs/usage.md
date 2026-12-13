# Using Another NPC Indicator

A RuneLite plugin for highlighting a single spawn, an NPC ID, or everyone with the same displayed name. Combine eight drawing styles, organize tags by encounter, and share them through the clipboard.

Open **RuneLite settings → Another NPC Indicator → General** to choose your default tag style and sidebar options. **Show NPC previews** starts on. Turn it off to skip model loading and open a compact editor with ID selection, group assignment, and style controls.

Turn off **Show sidebar icon** to hide the editor’s icon. Your highlights and Shift-right-click tagging stay active. **Edit tag (ANI)** can still open the editor. Its toolbar icon appears while you use it and hides again when you leave the panel.

## Adding and editing a highlight

1. Shift-right-click a Guard. Choose **Tag (ANI)** for every NPC with that ID or **Tag-all (ANI)** for all IDs named Guard. A new name tag previews the Guard you clicked. Unnamed NPCs only offer ID tagging.
2. In **NPC name or ID**, type at least two letters to see suggestions. Partial names and small typos work. Try **gen gra** for General Graardor. Click a suggestion or use ↑ and ↓, then press Enter to tag that name. Escape dismisses the list. A numeric ID saves just that definition. To highlight several Guard IDs with the same colors, expand **Guard** and choose them under **Highlight IDs**. An ID reused in two cities matches in both.
3. In plugin settings, **General** starts open and the eight style sections start collapsed. Expand a style such as **True tile** to set its **Default Border Color**, **Default Fill Color**, and **Border Thickness**. Each color supports opacity. A fully transparent fill leaves just the border visible.
4. In the sidebar, click an NPC’s name to expand its editor. Use the arrow on the right of a style to show or hide its color swatches. The checkbox controls whether that style is drawn. You can set colors and opacity while a style is off, then enable it when you’re ready. Close the color picker to save your choice. **Default** follows the plugin setting. **Reset** returns that swatch to the current plugin default. True tile shows the NPC’s full footprint at its position on the current game tick.
5. Click the eye to hide or show that tag. Unchecking one style remembers its colors. Collapsing the editor keeps the highlights visible if the tag is shown. Choose **⋯ → Delete tag…** on any NPC or **Remove tag** in its editor, then confirm the deletion.

**Un-tag (ANI)** removes the ID tag. **Un-tag-all (ANI)** removes the name tag. Both actions take effect immediately and preserve separate spawn tags. If a Guard has both an ID tag and a name tag, the ID tag takes priority. Removing it reveals the name tag’s highlights again.

Saved tags keep their visibility, selected styles, and overrides across restarts. Older tags keep their previous appearance, including the translucent true tile fill. Use **Reset** on an older tag to adopt a plugin default. To mark a single spawn, Shift-right-click a tagged actor, choose **Edit tag (ANI)**, then use its sidebar **⋯ → Tag this spawn separately**. An individual tag starts with the settings of its matching ID or name tag. It stays in the sidebar across deaths, teleports, world hops and client restarts. A loaded actor keeps its tag as it walks. If you see it despawn, ANI waits for its last slot in that scene so a neighboring NPC cannot inherit the highlight. When you travel or hop worlds, the plugin checks the original definition, plane and marked tile. A matching actor slot within eight tiles is preferred. With a different slot, the plugin requires a single candidate within eight tiles who is also within two tiles of the mark. A crowded spot or a long patrol can leave the tag waiting. Instanced tags use template coordinates and only match in instances.

Open a color swatch and adjust **Opacity** to change the alpha value independently of the RGB color. An alpha of 0 is fully transparent and 255 is fully opaque. Close the picker after changing the color. Its recent swatches let you reuse the same color and opacity on another tag.

Each style with a border has its own **Border Thickness** setting from 1 to 8 pixels. It starts at 2 pixels and applies to every NPC using that style in your RuneLite profile. The sidebar preview updates as you change it. Outline has a border only. Area has a fill only.

To narrow a name tag, expand it and open **Highlight IDs → Only checked IDs**. For example, on **Yama**, keep the combat form (ID 14176) checked and uncheck the seated form (ID 124), then click **Apply**. Every checked form uses the tag’s styles and colors. Clearing every checkbox keeps the tag with no matching forms. **All matching IDs, including future IDs** restores name-wide matching. Existing name tags start in this mode.

Expand a tag to see a static, three-quarter preview of its NPC. With several editors open, models load as you scroll them into view. The sidebar keeps the last four completed previews you scrolled past for quick return. The caption identifies the displayed NPC ID. When a name has several model variants, choose an ID in **Model** to remember it for this profile. **Automatic** prefers a selected form when available, favoring attackable forms, then forms with a combat level, then nearby actors within each category. You can still preview an excluded form. Its caption says **excluded** and its model appears without the tag’s highlights.

The preview shows a still frame of the selected NPC form’s idle pose, including when the NPC is off-screen. Forms without an idle animation use their static model. The preview updates as you toggle layers, change a swatch or adjust opacity. The tag and group eyes control the preview highlights too. The model stands still, so tile and true tile coincide. Lighting, textures and clickboxes are approximated for the sidebar view.

Shift-right-click a tagged NPC and choose **Edit tag (ANI)** to open its saved editor. If the NPC matches several tags, choose by tag and group. The sidebar expands the group and scrolls to the tag. If a filter hides it, the editor clears the filter.

When a name tag uses **Only checked IDs**, **Tag (ANI)** and **Un-tag (ANI)** check or uncheck the clicked form unless it has a separate ID tag. **Tag-all (ANI)** restores all matching IDs and keeps the tag’s colors, group, and preview.

Use **⋯ → Copy appearance** on one saved NPC and **⋯ → Paste appearance** on another. This copies the enabled styles, custom colors and opacity, including prepared colors on disabled styles. Colors using a plugin default continue to follow that default. The destination keeps its group, visibility, NPC selection and preview model.

## Organizing tags into groups

Use **Filter highlights** below the **Import…** and **Export all** buttons to search saved tags as you type. Part of an NPC or group name is enough. A group name shows its members, including hidden tags. Enter a full numeric ID to find exact-ID tags, individual spawns with that ID, and name tags that include it. For example, **14176** can find both an exact Yama tag and an all-IDs Yama tag. Click **×** or erase the search to return to your previous scroll position and open groups, NPCs, and styles. Tag edits you make while filtering are saved normally.

Click **New group** next to **Filter highlights** and enter a name, then expand an NPC and choose its **Group**. On an empty profile the button appears next to **Groups**. Existing tags start in **Ungrouped**. Each tag belongs to one group. Saved tags keep their membership after a restart.

Drag the dotted handle beside a group or an NPC to the orange insertion line. NPCs reorder within their own group. New groups and new tags appear at the end of their respective lists. Your RuneLite profile remembers the order. When filtering, dragging rearranges the visible results while hidden entries keep their positions.

Click a group’s eye to hide or show all its highlights. An individually hidden NPC stays hidden when the group is shown again. Click the group name to collapse or expand its sidebar list. Use **⋯ → Remove group, keep tags…** to move its members into **Ungrouped**. **Delete group and tags…** removes the group and every tag in it, including hidden and filtered entries. Check the total in the confirmation dialog before deleting.

Groups with 200 or more tags start collapsed. Expand one to see its first 200 entries. **Show more** reveals the next section. Filtering searches every tag, including entries you haven’t opened. Group totals and exports include the whole group.

## Sharing and importing highlights

- Expand a saved tag and click **Export NPC** to share its name, exact ID, or individual location and styles. Name tags include any ID selection. Importing a different selection for an existing name prompts you to keep or replace that tag. Shares containing an ID selection require a plugin version with this feature.
- **One group.** Choose **⋯ → Export group**. This includes the group’s visibility and all its saved tags. Empty groups can be shared.
- **Everything.** Click **Export all** to copy all saved tags and groups.

Choose **Import… → Paste shared highlights…**, paste the JSON, then click **Preview**.

1. Click a row to compare **Yours** and **Incoming** side by side. Orange labels mark changes to group, visibility, matching IDs, styles, colors or opacity. **Differences only** hides unchanged settings for a conflict. Hover over a color for its exact alpha value.
2. Check the NPCs you want in the **Import** column. **Select new** checks only new tags and resets conflicts to **Keep mine**. Use **Clear selection** to start from scratch. Identical tags are skipped. Check a conflict to replace your tag, including its group assignment.
3. Review the counts and click **Import selected**. Skipping every tag in a group skips creating that group. **Include empty groups** applies only to groups that were empty in the original export.

A fresh profile receives the exported group order and NPC order within each group. When merging, existing groups and tags keep their positions. New groups append in the sender’s order. Tabs in pasted group names become spaces. New tags and tags moved by a replacement append to their destination in the sender’s order, regardless of the order you checked them.

Large imports save up to 32 tags per client tick. Keep the same RuneLite profile open and wait for the import to finish before editing highlights. Switching profiles, disabling the plugin, or changing highlights can stop a batch import. Tags already saved remain in the original profile. Preview the same import again to see what remains.

The preview matches names case-insensitively, exact IDs numerically, and individual tags by their saved selector. Older unnamed-ID shares retain their scope.

Groups with the same name are reused and keep their local visibility. New groups take the sender’s visibility. Each exported tag carries a fixed color and opacity for every enabled layer, including swatches that inherit a default. Explicit overrides on disabled layers are also preserved. Importing sets those colors on the incoming tag. **Reset** reconnects an imported swatch to your own default. Older shares are accepted and their embedded palette supplies any missing tag colors. Contradictory entries within a single export, invalid colors and unsupported formats stop the import before any changes are written.

### Importing from another plugin

Choose **Import… → Better NPC Highlight** or **Import… → NPC Indicators** in the RuneLite profile containing your tags. Review the same comparison, check the tags you want and click **Import selected**. Each source gets a group when you import its tags. The plugin reads saved settings even while the source plugin is disabled. Importing the same settings again skips identical entries.

- **Better NPC Highlight** imports all eight scene styles, including disabled layers and their colors. It resolves the global palette, per-style colors, presets and hex suffixes with opacity. If an ID overrides a name for one style, that ID keeps the other matching name styles.
- **NPC Indicators** imports saved **Tag-All** names with their scene styles, border and fill colors, and applicable per-ID overrides. Its individual **Tag** selections exist only in memory. Use **Tag this spawn separately** in ANI to save one of those guards.
- Wildcards expand to names present in the current NPC cache. Re-import to include newly added names. The migration covers static scene highlights. Labels, respawn timers, Slayer-task conditions, rendering filters and cycling colors are outside that format.

## Drawing order

Layers are drawn across all matched NPCs from bottom to top.

| Layer | What it shows |
| --- | --- |
| 1. True tile | Full footprint at the NPC’s server position |
| 2. Southwest true tile | Southwest square of that server footprint |
| 3. Tile | Full footprint at the model’s interpolated position |
| 4. Southwest tile | Southwest square of the moving footprint |
| 5. Area | Fill inside the model’s convex hull |
| 6. Hull | Configurable border and fill around the convex hull |
| 7. Clickbox | Projected clickable model shape |
| 8. Outline | Model silhouette, drawn last so the other fills stay behind its edge |

While you hold Shift, ANI adds **Tag (ANI)** and **Tag-all (ANI)** above each NPC’s **Examine** entry. Existing tags show the corresponding untag action, followed by **Edit tag (ANI)** when applicable. The actions use the name and level colors from Examine. Other plugins can insert their own actions nearby. If multiple plugins outline the same NPC, their drawings can overlap.
