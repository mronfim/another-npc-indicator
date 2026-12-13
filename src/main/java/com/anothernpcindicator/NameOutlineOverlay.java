package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.Stroke;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

@Singleton
final class NameOutlineOverlay extends Overlay
{
	// Complete each layer for every matched actor before painting the next one.
	static final List<HighlightStyle> DRAW_ORDER = List.of(
		HighlightStyle.TRUE_TILE, HighlightStyle.SW_TRUE_TILE, HighlightStyle.TILE, HighlightStyle.SW_TILE,
		HighlightStyle.AREA, HighlightStyle.HULL, HighlightStyle.CLICKBOX, HighlightStyle.OUTLINE);
	final Map<NPC, NameOutlines.Rule> matches = new IdentityHashMap<>();
	Map<HighlightColor, Color> defaultColors = Map.of();
	Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
	BorderWidths borderWidths = BorderWidths.DEFAULTS;
	private final Client client;
	private final ModelOutlineRenderer renderer;

	@Inject
	NameOutlineOverlay(Client client, ModelOutlineRenderer renderer)
	{
		this.client = client;
		this.renderer = renderer;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		for (HighlightStyle style : DRAW_ORDER)
		{
			for (Map.Entry<NPC, NameOutlines.Rule> entry : matches.entrySet())
			{
				NameOutlines.Rule rule = entry.getValue();
				if (rule.visible && rule.enabled.contains(style) && TagGroup.forRule(groups, rule).visible)
				{
					draw(graphics, entry.getKey(), rule, style);
				}
			}
		}
		return null;
	}

	private void draw(Graphics2D graphics, NPC npc, NameOutlines.Rule rule, HighlightStyle style)
	{
		if (style == HighlightStyle.OUTLINE)
		{
			renderer.drawOutline(npc, borderWidths.outline, rule.color(HighlightColor.OUTLINE_BORDER, defaultColors), 0);
			return;
		}
		Shape shape = shape(npc, style);
		if (shape == null)
		{
			return;
		}
		paintShape(graphics, shape, style, rule, defaultColors, borderWidths);
	}

	static void paintShape(Graphics2D graphics, Shape shape, HighlightStyle style, NameOutlines.Rule rule,
		Map<HighlightColor, Color> defaultColors, BorderWidths borderWidths)
	{
		// Area has only a fill. The other shapes have a border followed by a fill channel.
		HighlightColor fill = style.channels.get(style.channels.size() - 1);
		graphics.setColor(rule.color(fill, defaultColors));
		graphics.fill(shape);
		if (style != HighlightStyle.AREA)
		{
			Stroke previous = graphics.getStroke();
			graphics.setStroke(borderWidths.stroke(style));
			graphics.setColor(rule.color(style.channels.get(0), defaultColors));
			graphics.draw(shape);
			graphics.setStroke(previous);
		}
	}

	private Shape shape(NPC npc, HighlightStyle style)
	{
		switch (style)
		{
			case AREA:
			case HULL:
				return npc.getConvexHull();
			case CLICKBOX:
				LocalPoint location = npc.getLocalLocation();
				Model model = npc.getModel();
				if (location == null || model == null)
				{
					return null;
				}
				int height = Perspective.getFootprintTileHeight(client, location, npc.getWorldView().getPlane(), npc.getFootprintSize())
					- npc.getAnimationHeightOffset();
				return Perspective.getClickbox(client, npc.getWorldView(), model, npc.getCurrentOrientation(),
					location.getX(), location.getY(), height);
			default:
				return tile(npc, style);
		}
	}

	private Shape tile(NPC npc, HighlightStyle style)
	{
		NPCComposition form = npc.getTransformedComposition();
		if (form == null)
		{
			return null;
		}
		int size = form.getSize();
		int offset = (size - 1) * Perspective.LOCAL_TILE_SIZE / 2;
		if (style == HighlightStyle.SW_TRUE_TILE || style == HighlightStyle.TRUE_TILE)
		{
			// Server coordinates identify the southwest tile. Projection takes a center.
			LocalPoint sw = LocalPoint.fromWorld(npc.getWorldView(), npc.getWorldLocation());
			if (sw == null)
			{
				return null;
			}
			return style == HighlightStyle.SW_TRUE_TILE ? Perspective.getCanvasTilePoly(client, sw)
				: Perspective.getCanvasTileAreaPoly(client, sw.plus(offset, offset), size);
		}
		LocalPoint center = npc.getLocalLocation();
		if (center == null)
		{
			return null;
		}
		return style == HighlightStyle.SW_TILE ? Perspective.getCanvasTilePoly(client, center.plus(-offset, -offset))
			: Perspective.getCanvasTileAreaPoly(client, center, size);
	}
}
