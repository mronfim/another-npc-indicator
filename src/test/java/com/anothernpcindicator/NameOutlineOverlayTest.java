package com.anothernpcindicator;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import org.junit.Test;
import org.mockito.MockedStatic;

import static com.anothernpcindicator.HighlightStyle.OUTLINE;
import static com.anothernpcindicator.HighlightStyle.TRUE_TILE;
import static com.anothernpcindicator.HighlightColor.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NameOutlineOverlayTest
{
	@Test
	public void projectsMovingAndTrueCornersSeparatelyAndPaintsCompleteLayersAcrossActors()
	{
		Client client = mock(Client.class);
		ModelOutlineRenderer renderer = mock(ModelOutlineRenderer.class);
		NameOutlineOverlay overlay = new NameOutlineOverlay(client, renderer);
		AnotherNpcIndicatorConfig config = mock(AnotherNpcIndicatorConfig.class);
		when(config.trueTileWidth()).thenReturn(1);
		when(config.swTrueTileWidth()).thenReturn(2);
		when(config.tileWidth()).thenReturn(3);
		when(config.swTileWidth()).thenReturn(4);
		when(config.hullWidth()).thenReturn(5);
		when(config.clickboxWidth()).thenReturn(6);
		when(config.outlineWidth()).thenReturn(7);
		overlay.borderWidths = new BorderWidths(config);
		WorldView view = mock(WorldView.class);
		when(view.getSizeX()).thenReturn(104);
		when(view.getSizeY()).thenReturn(104);
		when(view.getId()).thenReturn(7);
		LocalPoint trueSw = LocalPoint.fromScene(10, 20, view);
		LocalPoint moving = trueSw.plus(150, 200);
		NPCComposition form = mock(NPCComposition.class);
		when(form.getSize()).thenReturn(2);
		Model model = mock(Model.class);
		Polygon hull = new Polygon();
		NameOutlines.Rule rule = new NameOutlines.Rule("Giant", EnumSet.allOf(HighlightStyle.class));
		for (HighlightColor channel : HighlightColor.values())
		{
			rule.overrides.put(channel, new Color(120, channel.ordinal(), 190));
		}
		NPC first = mock(NPC.class), second = mock(NPC.class);
		for (NPC npc : List.of(first, second))
		{
			when(npc.getWorldView()).thenReturn(view);
			when(npc.getWorldLocation()).thenReturn(new WorldPoint(10, 20, 0));
			when(npc.getLocalLocation()).thenReturn(moving);
			when(npc.getTransformedComposition()).thenReturn(form);
			when(npc.getFootprintSize()).thenReturn(2);
			when(npc.getAnimationHeightOffset()).thenReturn(10);
			when(npc.getCurrentOrientation()).thenReturn(512);
			when(npc.getModel()).thenReturn(model);
			when(npc.getConvexHull()).thenReturn(hull);
			overlay.matches.put(npc, rule);
		}
		Graphics2D graphics = mock(Graphics2D.class);
		List<Integer> strokes = new ArrayList<>();
		doAnswer(call -> strokes.add((int) call.getArgument(0, BasicStroke.class).getLineWidth()))
			.when(graphics).setStroke(any(BasicStroke.class));
		List<Color> calls = new ArrayList<>();
		doAnswer(call -> calls.add(call.getArgument(0))).when(graphics).setColor(any());
		doAnswer(call -> calls.add(call.getArgument(2))).when(renderer).drawOutline(any(NPC.class), anyInt(), any(), anyInt());
		try (MockedStatic<Perspective> geometry = mockStatic(Perspective.class))
		{
			Polygon trueTile = new Polygon(), trueCorner = new Polygon(), tile = new Polygon(), corner = new Polygon(), click = new Polygon();
			geometry.when(() -> Perspective.getCanvasTileAreaPoly(client, trueSw.plus(64, 64), 2)).thenReturn(trueTile);
			geometry.when(() -> Perspective.getCanvasTilePoly(client, trueSw)).thenReturn(trueCorner);
			geometry.when(() -> Perspective.getCanvasTileAreaPoly(client, moving, 2)).thenReturn(tile);
			geometry.when(() -> Perspective.getCanvasTilePoly(client, moving.plus(-64, -64))).thenReturn(corner);
			geometry.when(() -> Perspective.getFootprintTileHeight(client, moving, 0, 2)).thenReturn(100);
			geometry.when(() -> Perspective.getClickbox(client, view, model, 512, moving.getX(), moving.getY(), 90)).thenReturn(click);
			overlay.render(graphics);
			assertEquals(List.of(1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6), strokes);
			verify(renderer).drawOutline(first, 7, rule.overrides.get(OUTLINE_BORDER), 0);
			verify(renderer).drawOutline(second, 7, rule.overrides.get(OUTLINE_BORDER), 0);
			for (Polygon shape : List.of(trueTile, trueCorner, tile, corner, click))
			{
				verify(graphics, times(2)).fill(shape);
				verify(graphics, times(2)).draw(shape);
			}
			verify(graphics, times(4)).fill(hull);
			verify(graphics, times(2)).draw(hull);
			List<Color> expected = new ArrayList<>();
			for (List<HighlightColor> layer : List.of(List.of(TILE_FILL, TILE_BORDER), List.of(SW_TRUE_TILE_FILL, SW_TRUE_TILE_BORDER),
				List.of(MOVING_TILE_FILL, MOVING_TILE_BORDER), List.of(SW_TILE_FILL, SW_TILE_BORDER), List.of(AREA_FILL),
				List.of(HULL_FILL, HULL_BORDER), List.of(CLICKBOX_FILL, CLICKBOX_BORDER), List.of(OUTLINE_BORDER)))
			{
				layer.forEach(channel -> expected.add(rule.overrides.get(channel)));
				layer.forEach(channel -> expected.add(rule.overrides.get(channel)));
			}
			assertEquals(expected, calls);
		}
	}

	@Test
	public void projectsServerFootprintInActorsViewAndDrawsEachVisibleStyle()
	{
		Client client = mock(Client.class);
		ModelOutlineRenderer renderer = mock(ModelOutlineRenderer.class);
		NameOutlineOverlay overlay = new NameOutlineOverlay(client, renderer);
		NPC npc = mock(NPC.class);
		WorldView view = mock(WorldView.class);
		when(view.getBaseX()).thenReturn(3200);
		when(view.getBaseY()).thenReturn(3200);
		when(view.getSizeX()).thenReturn(104);
		when(view.getSizeY()).thenReturn(104);
		when(view.getId()).thenReturn(7);
		when(npc.getWorldView()).thenReturn(view);
		when(npc.getWorldLocation()).thenReturn(new WorldPoint(3210, 3220, 0));
		NPCComposition form = mock(NPCComposition.class);
		when(npc.getTransformedComposition()).thenReturn(form);
		when(form.getSize()).thenReturn(3);
		LocalPoint center = LocalPoint.fromScene(11, 21, view);
		NameOutlines.Rule rule = new NameOutlines.Rule("Test NPC", Color.BLUE);
		rule.overrides.put(TILE_BORDER, Color.ORANGE);
		rule.overrides.put(TILE_FILL, Color.GREEN);
		rule.enabled.add(TRUE_TILE);
		overlay.matches.put(npc, rule);
		BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		try (MockedStatic<Perspective> projection = mockStatic(Perspective.class))
		{
			Polygon polygon = new Polygon(new int[]{3, 17, 17, 3}, new int[]{3, 3, 17, 17}, 4);
			projection.when(() -> Perspective.getCanvasTileAreaPoly(client, center, 3)).thenReturn(polygon);
			overlay.render(graphics);
			verify(renderer).drawOutline(npc, 2, Color.BLUE, 0);
			assertEquals(Color.ORANGE.getRGB(), image.getRGB(3, 10));
			assertEquals(Color.GREEN.getRGB(), image.getRGB(10, 10));

			rule.enabled.remove(OUTLINE);
			overlay.render(graphics);
			verifyNoMoreInteractions(renderer);
			projection.verify(() -> Perspective.getCanvasTileAreaPoly(client, center, 3), times(2));
			rule.visible = false;
			rule.enabled.add(OUTLINE);
			overlay.render(graphics);
			verifyNoMoreInteractions(renderer);
			projection.verifyNoMoreInteractions();
			rule.visible = true;
			rule.enabled.remove(TRUE_TILE);
			overlay.render(graphics);
			verify(renderer, times(2)).drawOutline(npc, 2, Color.BLUE, 0);
			projection.verifyNoMoreInteractions();
		}
		finally
		{
			graphics.dispose();
		}
	}
}
