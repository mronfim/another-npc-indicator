package com.anothernpcindicator;

import java.awt.Color;
import java.util.Set;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(NameOutlines.GROUP)
public interface AnotherNpcIndicatorConfig extends Config
{
	String SHOW_SIDEBAR_ICON = "showSidebarIcon";
	String SHOW_NPC_PREVIEWS = "showNpcPreviews";

	@ConfigSection(name = "General", description = "Sidebar options and the starting style for new tags",
		position = 0, closedByDefault = false)
	String GENERAL = "general";

	@ConfigSection(name = "Outline", description = "Default outline color and border thickness",
		position = 1, closedByDefault = true)
	String OUTLINE_SECTION = "outline";

	@ConfigSection(name = "True tile", description = "Defaults for the NPC’s tile on the current game tick",
		position = 2, closedByDefault = true)
	String TRUE_TILE_SECTION = "trueTile";

	@ConfigSection(name = "Tile", description = "Defaults for the tile under the moving NPC model",
		position = 3, closedByDefault = true)
	String TILE_SECTION = "tile";

	@ConfigSection(name = "Southwest tile", description = "Defaults for the southwest tile under the moving NPC model",
		position = 4, closedByDefault = true)
	String SW_TILE_SECTION = "swTile";

	@ConfigSection(name = "Southwest true tile", description = "Defaults for the southwest tile on the current game tick",
		position = 5, closedByDefault = true)
	String SW_TRUE_TILE_SECTION = "swTrueTile";

	@ConfigSection(name = "Hull", description = "Defaults for the shape enclosing the NPC model",
		position = 6, closedByDefault = true)
	String HULL_SECTION = "hull";

	@ConfigSection(name = "Area", description = "Default fill color and opacity for the area inside the NPC hull",
		position = 7, closedByDefault = true)
	String AREA_SECTION = "area";

	@ConfigSection(name = "Clickbox", description = "Defaults for the clickable area of the NPC model",
		position = 8, closedByDefault = true)
	String CLICKBOX_SECTION = "clickbox";

	enum DefaultStyles
	{
		OUTLINE("Outline", HighlightStyle.OUTLINE),
		TRUE_TILE("True tile", HighlightStyle.TRUE_TILE),
		BOTH("Outline and true tile", HighlightStyle.OUTLINE, HighlightStyle.TRUE_TILE),
		TILE("Tile", HighlightStyle.TILE),
		SW_TILE("Southwest tile", HighlightStyle.SW_TILE),
		SW_TRUE_TILE("Southwest true tile", HighlightStyle.SW_TRUE_TILE),
		HULL("Hull", HighlightStyle.HULL),
		AREA("Area", HighlightStyle.AREA),
		CLICKBOX("Clickbox", HighlightStyle.CLICKBOX);

		private final String label;
		final Set<HighlightStyle> styles;

		DefaultStyles(String label, HighlightStyle... styles)
		{
			this.label = label;
			this.styles = Set.of(styles);
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	@ConfigItem(keyName = SHOW_SIDEBAR_ICON, name = "Show sidebar icon",
		description = "Show the NPC highlights editor in the RuneLite sidebar. Highlights and Shift-right-click tagging stay active when hidden.",
		section = GENERAL, position = 0)
	default boolean showSidebarIcon()
	{
		return true;
	}

	@ConfigItem(keyName = SHOW_NPC_PREVIEWS, name = "Show NPC previews",
		description = "Load and display the NPC model and its highlights when you expand a tag in the sidebar.",
		section = GENERAL, position = 1)
	default boolean showNpcPreviews()
	{
		return true;
	}

	@ConfigItem(keyName = "defaultStyles", name = "Default tag style",
		description = "Styles enabled when creating a tag", section = GENERAL, position = 2)
	default DefaultStyles defaultStyles()
	{
		return DefaultStyles.OUTLINE;
	}

	@Alpha
	@ConfigItem(keyName = "outlineBorder", name = "Default Border Color",
		description = "Default color and opacity of the NPC outline", section = OUTLINE_SECTION, position = 0)
	default Color outlineBorder()
	{
		return Color.CYAN;
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "outlineWidth", name = "Border Thickness",
		description = "Outline border thickness for all tagged NPCs", section = OUTLINE_SECTION, position = 1)
	default int outlineWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "tileBorder", name = "Default Border Color",
		description = "Default color and opacity of the true tile border", section = TRUE_TILE_SECTION, position = 0)
	default Color tileBorder()
	{
		return new Color(0xffc857);
	}

	@Alpha
	@ConfigItem(keyName = "tileFill", name = "Default Fill Color",
		description = "Default color and opacity inside the true tile", section = TRUE_TILE_SECTION, position = 1)
	default Color tileFill()
	{
		return new Color(255, 200, 87, 42);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "trueTileWidth", name = "Border Thickness",
		description = "True tile border thickness for all tagged NPCs", section = TRUE_TILE_SECTION, position = 2)
	default int trueTileWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "movingTileBorder", name = "Default Border Color",
		description = "Default tile border color and opacity", section = TILE_SECTION, position = 0)
	default Color movingTileBorder()
	{
		return new Color(0x60cafa);
	}

	@Alpha
	@ConfigItem(keyName = "movingTileFill", name = "Default Fill Color",
		description = "Default tile fill color and opacity", section = TILE_SECTION, position = 1)
	default Color movingTileFill()
	{
		return new Color(0x3060cafa, true);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "tileWidth", name = "Border Thickness",
		description = "Tile border thickness for all tagged NPCs", section = TILE_SECTION, position = 2)
	default int tileWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "swTileBorder", name = "Default Border Color",
		description = "Default southwest tile border color and opacity", section = SW_TILE_SECTION, position = 0)
	default Color swTileBorder()
	{
		return new Color(0x61efa9);
	}

	@Alpha
	@ConfigItem(keyName = "swTileFill", name = "Default Fill Color",
		description = "Default southwest tile fill color and opacity", section = SW_TILE_SECTION, position = 1)
	default Color swTileFill()
	{
		return new Color(0x3061efa9, true);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "swTileWidth", name = "Border Thickness",
		description = "Southwest tile border thickness for all tagged NPCs", section = SW_TILE_SECTION, position = 2)
	default int swTileWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "swTrueTileBorder", name = "Default Border Color",
		description = "Default southwest true tile border color and opacity", section = SW_TRUE_TILE_SECTION, position = 0)
	default Color swTrueTileBorder()
	{
		return new Color(0xf78456);
	}

	@Alpha
	@ConfigItem(keyName = "swTrueTileFill", name = "Default Fill Color",
		description = "Default southwest true tile fill color and opacity", section = SW_TRUE_TILE_SECTION, position = 1)
	default Color swTrueTileFill()
	{
		return new Color(0x30f78456, true);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "swTrueTileWidth", name = "Border Thickness",
		description = "Southwest true tile border thickness for all tagged NPCs", section = SW_TRUE_TILE_SECTION, position = 2)
	default int swTrueTileWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "hullBorder", name = "Default Border Color",
		description = "Default hull border color and opacity", section = HULL_SECTION, position = 0)
	default Color hullBorder()
	{
		return new Color(0xd9a5fc);
	}

	@Alpha
	@ConfigItem(keyName = "hullFill", name = "Default Fill Color",
		description = "Default hull fill color and opacity", section = HULL_SECTION, position = 1)
	default Color hullFill()
	{
		return new Color(0x00d9a5fc, true);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "hullWidth", name = "Border Thickness",
		description = "Hull border thickness for all tagged NPCs", section = HULL_SECTION, position = 2)
	default int hullWidth()
	{
		return BorderWidths.DEFAULT;
	}

	@Alpha
	@ConfigItem(keyName = "areaFill", name = "Default Fill Color",
		description = "Default area fill color and opacity", section = AREA_SECTION, position = 0)
	default Color areaFill()
	{
		return new Color(0x30b896de, true);
	}

	@Alpha
	@ConfigItem(keyName = "clickboxBorder", name = "Default Border Color",
		description = "Default clickbox border color and opacity", section = CLICKBOX_SECTION, position = 0)
	default Color clickboxBorder()
	{
		return new Color(0xed81ad);
	}

	@Alpha
	@ConfigItem(keyName = "clickboxFill", name = "Default Fill Color",
		description = "Default clickbox fill color and opacity", section = CLICKBOX_SECTION, position = 1)
	default Color clickboxFill()
	{
		return new Color(0x30ed81ad, true);
	}

	@Range(min = 1, max = BorderWidths.MAX)
	@Units(Units.PIXELS)
	@ConfigItem(keyName = "clickboxWidth", name = "Border Thickness",
		description = "Clickbox border thickness for all tagged NPCs", section = CLICKBOX_SECTION, position = 2)
	default int clickboxWidth()
	{
		return BorderWidths.DEFAULT;
	}
}
