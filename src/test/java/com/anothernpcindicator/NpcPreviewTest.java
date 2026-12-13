package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.NpcOverrides;
import org.junit.Test;

import static com.anothernpcindicator.HighlightColor.*;
import static com.anothernpcindicator.HighlightStyle.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NpcPreviewTest
{
	private final Client client = mock(Client.class);
	private final NPCComposition form = mock(NPCComposition.class);
	private final Model live = mock(Model.class);
	private final Map<HighlightColor, Color> colors = new EnumMap<>(HighlightColor.class);
	private final float[] x = {-45, 45, 0, 0};

	public NpcPreviewTest()
	{
		when(form.getId()).thenReturn(11);
		when(form.getSize()).thenReturn(2);
		when(form.getWidthScale()).thenReturn(128);
		when(form.getHeightScale()).thenReturn(128);
		when(live.getVerticesCount()).thenReturn(4);
		when(live.getVerticesX()).thenReturn(x);
		when(live.getVerticesY()).thenReturn(new float[]{0, 0, 0, -100});
		when(live.getVerticesZ()).thenReturn(new float[]{-25, -25, 25, 0});
		when(live.getFaceCount()).thenReturn(4);
		when(live.getFaceIndices1()).thenReturn(new int[]{0, 1, 0, 0});
		when(live.getFaceIndices2()).thenReturn(new int[]{1, 2, 2, 1});
		when(live.getFaceIndices3()).thenReturn(new int[]{3, 3, 3, 2});
		when(live.getFaceColors1()).thenReturn(new int[]{5000, 5050, 5065, 5075});
		when(live.getFaceColors3()).thenReturn(new int[]{-1, -1, -1, -1});
		for (HighlightColor channel : HighlightColor.values()) colors.put(channel, Color.RED);
	}

	@Test
	public void allEightLayersPaintOnTheActualMeshAndHonorVisibilityOrderAndOpacity()
	{
		NPC actor = mock(NPC.class);
		when(actor.getAnimation()).thenReturn(-1);
		when(actor.getPoseAnimation()).thenReturn(17);
		when(actor.getIdlePoseAnimation()).thenReturn(17);
		when(actor.getModel()).thenReturn(live);
		NpcPreviewMesh mesh = NpcPreviewMesh.load(client, form, actor, false);
		x[0] = -10000;
		assertEquals(-45, mesh.x[0], 0); // RuneLite may reuse and animate its vertex buffer.
		NpcPreviewScene scene = new NpcPreviewScene(mesh);
		NameOutlines.Rule rule = new NameOutlines.Rule("Guard", EnumSet.noneOf(HighlightStyle.class));
		int[] base = pixels(scene, rule, true);
		assertTrue(Arrays.stream(base).anyMatch(pixel -> (pixel >>> 24) != 0));
		assertTrue(Arrays.stream(base).anyMatch(pixel -> pixel == 0));
		AnotherNpcIndicatorConfig config = new AnotherNpcIndicatorConfig()
		{
			@Override public int outlineWidth() { return BorderWidths.MAX; }
			@Override public int trueTileWidth() { return 6; }
		};
		BorderWidths wider = new BorderWidths(config);
		for (HighlightStyle style : HighlightStyle.values())
		{
			rule.enabled.clear();
			rule.enabled.add(style);
			int[] normal = pixels(scene, rule, true);
			assertFalse(style.label, Arrays.equals(base, normal));
			int[] changed = pixels(scene, rule, wider, true);
			if (style == OUTLINE || style == TRUE_TILE)
			{
				assertTrue(style.label, Arrays.stream(changed).filter(p -> p == Color.RED.getRGB()).count()
					> Arrays.stream(normal).filter(p -> p == Color.RED.getRGB()).count());
			}
			else assertArrayEquals(style.label, normal, changed);
			assertArrayEquals(base, pixels(scene, rule, false));
			rule.visible = false;
			assertArrayEquals(base, pixels(scene, rule, true));
			rule.visible = true;
		}
		rule.enabled.clear();
		rule.enabled.add(TRUE_TILE);
		rule.enabled.add(TILE);
		colors.put(MOVING_TILE_FILL, Color.BLUE);
		colors.put(MOVING_TILE_BORDER, Color.BLUE);
		int[] layered = pixels(scene, rule, true);
		rule.enabled.remove(TRUE_TILE);
		assertArrayEquals(layered, pixels(scene, rule, true));
		rule.changeColor(MOVING_TILE_FILL, new Color(0, 255, 0, 43), false);
		assertFalse(Arrays.equals(layered, pixels(scene, rule, true)));
		rule.changeColor(MOVING_TILE_FILL, null, false);
		assertArrayEquals(layered, pixels(scene, rule, true));
	}

	@Test
	public void workerColorsUseCopiedLuminanceAndOpacityEvenWhenClientBuffersAreReused()
	{
		NPC actor = mock(NPC.class);
		when(actor.getAnimation()).thenReturn(-1);
		when(actor.getModel()).thenReturn(live);
		int[] first = {5000, 5000, 5000, 5000};
		int[] last = {-1, -1, -2, -1};
		byte[] alpha = {0, 37, 0, (byte) 255};
		when(live.getFaceColors1()).thenReturn(first);
		when(live.getFaceColors3()).thenReturn(last);
		when(live.getFaceTransparencies()).thenReturn(alpha);
		NpcPreviewMesh mesh = NpcPreviewMesh.load(client, form, actor, false);
		first[0] = 0;
		Arrays.fill(last, -1);
		Arrays.fill(alpha, (byte) 0);
		assertEquals(255, mesh.faceColor(0).getAlpha());
		assertEquals(218, mesh.faceColor(1).getAlpha());
		assertEquals(mesh.faceColor(0).getRGB() & 0xffffff, mesh.faceColor(1).getRGB() & 0xffffff);
		assertNull(mesh.faceColor(2));
		assertNull(mesh.faceColor(3));
	}

	@Test
	public void offSceneModelWaitsForAllPartsThenAppliesDefinitionRecolorsAndScale()
	{
		ModelData a = mock(ModelData.class), b = mock(ModelData.class), merged = mock(ModelData.class);
		when(form.getModels()).thenReturn(new int[]{100, 150});
		when(form.getColorToReplace()).thenReturn(new short[]{12});
		when(form.getColorToReplaceWith()).thenReturn(new short[]{22});
		when(form.getWidthScale()).thenReturn(256);
		when(client.loadModelData(100)).thenReturn(a);
		assertNull(NpcPreviewMesh.load(client, form, null, false));
		when(client.loadModelData(150)).thenReturn(b);
		when(client.mergeModels(a, b)).thenReturn(merged);
		when(merged.cloneColors()).thenReturn(merged);
		when(merged.light()).thenReturn(live);
		IndexDataBase config = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(config);
		when(config.loadData(NpcDirectory.NPC_CONFIG_GROUP, 11)).thenReturn(new byte[]{0});
		NpcPreviewMesh snapshot = NpcPreviewMesh.load(client, form, null, false);
		verify(merged).recolor((short) 12, (short) 22);
		assertEquals(-90, snapshot.x[0], 0);
		assertEquals(-45, x[0], 0);
		assertEquals(11, snapshot.definition);
	}

	@Test
	public void offSceneClassicIdleRetriesColdFramesAndCopiesAStandingPoseBeforeScaling()
	{
		Model base = baseModel();
		IndexDataBase config = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(config);
		when(config.loadData(NpcDirectory.NPC_CONFIG_GROUP, 11)).thenReturn(new byte[]{13, 0, 23, 0});
		Animation seq = mock(Animation.class);
		when(client.loadAnimation(23)).thenReturn(seq);
		when(seq.getFrameLengths()).thenReturn(new int[]{4, 4});
		when(seq.getNumFrames()).thenReturn(2);
		when(client.applyTransformations(base, seq, 0, null, 0)).thenReturn(base);
		when(client.applyTransformations(base, seq, 1, null, 0)).thenReturn(base, live);
		when(form.getWidthScale()).thenReturn(256);
		assertNull(NpcPreviewMesh.load(client, form, null, false));
		NpcPreviewMesh snapshot = NpcPreviewMesh.load(client, form, null, false);
		x[0] = -4000; // The client can reuse the frame immediately after the snapshot.
		assertEquals(-90, snapshot.x[0], 0);
		assertEquals(0, base.getVerticesX()[0], 0);
	}

	@Test
	public void movingNpcUsesItsIdleSequenceOnTheBaseMeshAndKeepsACustomAppearance()
	{
		Model base = baseModel();
		NPC actor = mock(NPC.class);
		when(actor.getIdlePoseAnimation()).thenReturn(37);
		when(actor.getAnimation()).thenReturn(99);
		Animation seq = mock(Animation.class);
		when(client.loadAnimation(37)).thenReturn(seq);
		when(seq.isMayaAnim()).thenReturn(true);
		when(seq.getNumFrames()).thenReturn(50);
		when(client.applyTransformations(base, seq, 0, null, 0)).thenReturn(live);
		assertEquals(-45, NpcPreviewMesh.load(client, form, actor, false).x[0], 0);
		verify(actor, never()).getModel();
		verify(client, never()).getIndexConfig();
		when(actor.getModelOverrides()).thenReturn(mock(NpcOverrides.class));
		assertNull(NpcPreviewMesh.load(client, form, actor, false));
		when(actor.getModel()).thenReturn(live);
		assertNotNull(NpcPreviewMesh.load(client, form, actor, true));
		verify(actor, never()).setPoseAnimation(anyInt());
	}

	@Test
	public void missingAnimationFallsBackToUsableGeometryOnTheLastAttempt()
	{
		Model base = baseModel();
		when(base.getFaceCount()).thenReturn(4);
		doReturn(live.getFaceIndices1()).when(base).getFaceIndices1();
		doReturn(live.getFaceIndices2()).when(base).getFaceIndices2();
		doReturn(live.getFaceIndices3()).when(base).getFaceIndices3();
		doReturn(live.getFaceColors1()).when(base).getFaceColors1();
		doReturn(live.getFaceColors3()).when(base).getFaceColors3();
		IndexDataBase config = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(config);
		when(config.loadData(NpcDirectory.NPC_CONFIG_GROUP, 11)).thenReturn(new byte[]{13, 0, 23, 0});
		assertNull(NpcPreviewMesh.load(client, form, null, false));
		assertNotNull(NpcPreviewMesh.load(client, form, null, true));
	}

	private Model baseModel()
	{
		ModelData data = mock(ModelData.class);
		Model base = mock(Model.class);
		when(form.getModels()).thenReturn(new int[]{100});
		when(client.loadModelData(100)).thenReturn(data);
		when(data.shallowCopy()).thenReturn(data);
		when(data.light()).thenReturn(base);
		when(base.getVerticesCount()).thenReturn(4);
		when(base.getVerticesX()).thenReturn(new float[4]);
		when(base.getVerticesY()).thenReturn(new float[4]);
		when(base.getVerticesZ()).thenReturn(new float[4]);
		return base;
	}

	private int[] pixels(NpcPreviewScene scene, NameOutlines.Rule rule, boolean visible)
	{
		return pixels(scene, rule, BorderWidths.DEFAULTS, visible);
	}

	private int[] pixels(NpcPreviewScene scene, NameOutlines.Rule rule, BorderWidths widths, boolean visible)
	{
		BufferedImage image = new BufferedImage(NpcPreviewScene.WIDTH, NpcPreviewScene.HEIGHT, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		scene.paint(graphics, rule, colors, widths, visible);
		graphics.dispose();
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}
}
