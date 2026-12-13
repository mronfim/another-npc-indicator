package com.anothernpcindicator;

import java.awt.BasicStroke;
import java.util.EnumMap;

/** Immutable after construction so the overlay and sidebar can share a profile's drawing settings. */
final class BorderWidths
{
	static final int DEFAULT = 2;
	static final int MAX = 8;
	static final BorderWidths DEFAULTS = new BorderWidths(new AnotherNpcIndicatorConfig() {});

	final int outline;
	private final EnumMap<HighlightStyle, BasicStroke> strokes = new EnumMap<>(HighlightStyle.class);

	BorderWidths(AnotherNpcIndicatorConfig config)
	{
		outline = clamp(config.outlineWidth());
		strokes.put(HighlightStyle.TRUE_TILE, new BasicStroke(clamp(config.trueTileWidth())));
		strokes.put(HighlightStyle.TILE, new BasicStroke(clamp(config.tileWidth())));
		strokes.put(HighlightStyle.SW_TRUE_TILE, new BasicStroke(clamp(config.swTrueTileWidth())));
		strokes.put(HighlightStyle.SW_TILE, new BasicStroke(clamp(config.swTileWidth())));
		strokes.put(HighlightStyle.HULL, new BasicStroke(clamp(config.hullWidth())));
		strokes.put(HighlightStyle.CLICKBOX, new BasicStroke(clamp(config.clickboxWidth())));
	}

	private static int clamp(int value)
	{
		return Math.min(MAX, Math.max(1, value));
	}

	BasicStroke stroke(HighlightStyle style)
	{
		return strokes.get(style);
	}

	boolean sameAs(BorderWidths other)
	{
		return this == other || (outline == other.outline && strokes.equals(other.strokes));
	}
}
