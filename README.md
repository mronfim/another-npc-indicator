# Another NPC Indicator

Highlight one NPC, a particular ID, or every NPC with the same name in RuneLite. Combine a colored outline with a translucent tile, preview the result in the sidebar, and switch a whole encounter’s highlights on or off together.

![Guard highlights in RuneLite with blue tiles, the NPC model preview, color controls and a God Wars group](screenshot.png)

## Tag your first NPC

Hold **Shift** and right-click an NPC. ANI’s actions appear near **Examine**.

| To highlight | Choose |
| --- | --- |
| Every NPC with this ID | **Tag (ANI)** |
| Every NPC with this name | **Tag-all (ANI)** |
| Selected variants of a name | Open the name tag in the sidebar, then **Highlight IDs → Only checked IDs** |
| One spawn | Tag the NPC, choose **Edit tag (ANI)**, then **⋯ → Tag this spawn separately** |

Use **Edit tag (ANI)** to jump back to the matching editor. **Un-tag** and **Un-tag-all** remove the corresponding ID or name tag. A single spawn takes priority over an ID, and an ID takes priority over a name.

Individual tags survive restarts, travel and world hops. If the saved location matches several candidates and ANI cannot identify the spawn, the tag waits. [How spawn matching works](docs/usage.md#adding-and-editing-a-highlight)

## Customize a highlight

- Combine **Outline**, **Tile**, **True tile**, both **Southwest** variants, **Hull**, **Area** and **Clickbox**. Give each layer its own colors and opacity.
- Use the checkbox to enable a layer and the arrow to edit its colors, even while disabled. **Reset** follows the plugin default again.
- Choose a model in the preview to inspect different forms. Changing the preview leaves your **Highlight IDs** selection intact.
- Set default colors, border widths, the starting style and sidebar preferences in **RuneLite settings → Another NPC Indicator**.

## Organize and share

Create a group for an encounter, drag tags into your preferred order and use the eye to toggle the group. Search by NPC name, ID or group.

**Export NPC**, **Export group** and **Export all** copy JSON to the clipboard. Shared highlights carry their effective colors and leave the recipient’s default settings alone.

Use **Import…** to paste a share or migrate saved highlights from **Better NPC Highlight** or **NPC Indicators** in your active profile. Review the differences and choose what to import. Existing tags are kept unless you select a replacement. The original plugins’ settings stay intact.

[Full guide and migration details](docs/usage.md) · [Manual test checklist](docs/testing/in-game-checklist.md) · [BSD 2-Clause license](LICENSE)

## Development

The Gradle wrapper builds Java 11 bytecode. From the project root, run `./gradlew build` to compile and test, or `./gradlew run` to launch the development client. On Windows use `.\gradlew.bat`. Follow RuneLite’s [Jagex Account instructions](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts) to sign in.
