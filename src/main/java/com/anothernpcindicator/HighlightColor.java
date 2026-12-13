package com.anothernpcindicator;

import java.awt.Color;
import java.util.function.Function;

enum HighlightColor
{
	OUTLINE_BORDER("Border", AnotherNpcIndicatorConfig::outlineBorder),
	TILE_BORDER("Border", AnotherNpcIndicatorConfig::tileBorder),
	TILE_FILL("Fill", AnotherNpcIndicatorConfig::tileFill),
	MOVING_TILE_BORDER("Border", AnotherNpcIndicatorConfig::movingTileBorder),
	MOVING_TILE_FILL("Fill", AnotherNpcIndicatorConfig::movingTileFill),
	SW_TILE_BORDER("Border", AnotherNpcIndicatorConfig::swTileBorder),
	SW_TILE_FILL("Fill", AnotherNpcIndicatorConfig::swTileFill),
	SW_TRUE_TILE_BORDER("Border", AnotherNpcIndicatorConfig::swTrueTileBorder),
	SW_TRUE_TILE_FILL("Fill", AnotherNpcIndicatorConfig::swTrueTileFill),
	HULL_BORDER("Border", AnotherNpcIndicatorConfig::hullBorder),
	HULL_FILL("Fill", AnotherNpcIndicatorConfig::hullFill),
	AREA_FILL("Fill", AnotherNpcIndicatorConfig::areaFill),
	CLICKBOX_BORDER("Border", AnotherNpcIndicatorConfig::clickboxBorder),
	CLICKBOX_FILL("Fill", AnotherNpcIndicatorConfig::clickboxFill);

	final String label;
	final Function<AnotherNpcIndicatorConfig, Color> defaultColor;

	HighlightColor(String label, Function<AnotherNpcIndicatorConfig, Color> defaultColor)
	{
		this.label = label;
		this.defaultColor = defaultColor;
	}
}
