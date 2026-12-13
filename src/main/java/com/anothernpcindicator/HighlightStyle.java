package com.anothernpcindicator;

import java.util.List;

enum HighlightStyle
{
	OUTLINE("Outline", HighlightColor.OUTLINE_BORDER),
	TRUE_TILE("True tile", HighlightColor.TILE_BORDER, HighlightColor.TILE_FILL),
	TILE("Tile", HighlightColor.MOVING_TILE_BORDER, HighlightColor.MOVING_TILE_FILL),
	SW_TILE("Southwest tile", HighlightColor.SW_TILE_BORDER, HighlightColor.SW_TILE_FILL),
	SW_TRUE_TILE("Southwest true tile", HighlightColor.SW_TRUE_TILE_BORDER, HighlightColor.SW_TRUE_TILE_FILL),
	HULL("Hull", HighlightColor.HULL_BORDER, HighlightColor.HULL_FILL),
	AREA("Area", HighlightColor.AREA_FILL),
	CLICKBOX("Clickbox", HighlightColor.CLICKBOX_BORDER, HighlightColor.CLICKBOX_FILL);

	final String label;
	final List<HighlightColor> channels;

	HighlightStyle(String label, HighlightColor... channels)
	{
		this.label = label;
		this.channels = List.of(channels);
	}
}
