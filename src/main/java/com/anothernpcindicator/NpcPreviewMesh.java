package com.anothernpcindicator;

import java.awt.Color;
import java.util.Arrays;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.JagexColor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.TextureProvider;

/** Copies the model on the client thread. Animated actor models can reuse their arrays on the next frame. */
final class NpcPreviewMesh
{
	final int definition, tiles;
	final boolean boundingBox;
	final float[] x, y, z;
	final int[] a, b, c;
	private final int[] faceColors;

	static NpcPreviewMesh load(Client client, NPCComposition form, NPC actor, boolean lastAttempt)
	{
		int idle = actor == null ? -1 : actor.getIdlePoseAnimation();
		if (actor != null)
		{
			boolean standing = idle >= 0 && actor.getAnimation() == -1 && actor.getPoseAnimation() == idle;
			boolean customModel = actor.getModelOverrides() != null;
			if (standing || (customModel && lastAttempt))
			{
				NpcPreviewMesh live = snapshot(client, form, actor.getModel(), false);
				if (live != null) return live;
			}
			// A server-supplied appearance can use a different skeleton from the definition.
			if (customModel && !lastAttempt) return null;
		}

		Model base = definitionModel(client, form);
		if (base != null)
		{
			if (idle < 0)
			{
				IndexDataBase config = client.getIndexConfig();
				byte[] record = config == null ? null : config.loadData(NpcDirectory.NPC_CONFIG_GROUP, form.getId());
				if (record == null && !lastAttempt) return null;
				idle = NpcIdlePose.fromDefinition(record);
			}
			if (idle >= 0)
			{
				Animation animation = client.loadAnimation(idle);
				Model posed = standingFrame(client, base, animation, lastAttempt);
				if (posed != null) return snapshot(client, form, posed, true);
				if (!lastAttempt) return null;
			}
		}
		if (base == null && !lastAttempt) return null;
		if (actor != null)
		{
			NpcPreviewMesh live = snapshot(client, form, actor.getModel(), false);
			if (live != null) return live;
		}
		return snapshot(client, form, base, true);
	}

	private static Model definitionModel(Client client, NPCComposition form)
	{
		int[] ids = form.getModels();
		if (ids == null || ids.length == 0) return null;
		ModelData[] parts = new ModelData[ids.length];
		for (int i = 0; i < ids.length; i++)
		{
			parts[i] = client.loadModelData(ids[i]);
			if (parts[i] == null) return null;
		}
		ModelData data = parts.length == 1 ? parts[0].shallowCopy() : client.mergeModels(parts);
		short[] from = form.getColorToReplace(), to = form.getColorToReplaceWith();
		if (from != null && to != null)
		{
			data = data.cloneColors();
			for (int i = 0; i < Math.min(from.length, to.length); i++)
			{
				data.recolor(from[i], to[i]);
			}
		}
		return data.light();
	}

	private static Model standingFrame(Client client, Model base, Animation sequence, boolean lastAttempt)
	{
		if (sequence == null || (!sequence.isMayaAnim() && sequence.getFrameLengths() == null)) return null;
		int frames = sequence.getNumFrames();
		if (frames < 1) return null;
		Model posed = client.applyTransformations(base, sequence, 0, null, 0);
		if (hasMoved(base, posed)) return posed;
		// Frame zero can be the bind pose. A cold animation cache also returns unchanged vertices.
		if (frames > 1)
		{
			posed = client.applyTransformations(base, sequence, frames / 2, null, 0);
			if (hasMoved(base, posed)) return posed;
		}
		return lastAttempt && posed != null && posed.getVerticesCount() == base.getVerticesCount()
			&& posed.getFaceCount() > 0 ? posed : null;
	}

	private static boolean hasMoved(Model base, Model posed)
	{
		int n = base.getVerticesCount();
		return posed != null && posed.getVerticesCount() == n && n > 0
			&& (!Arrays.equals(base.getVerticesY(), 0, n, posed.getVerticesY(), 0, n)
			|| !Arrays.equals(base.getVerticesX(), 0, n, posed.getVerticesX(), 0, n)
			|| !Arrays.equals(base.getVerticesZ(), 0, n, posed.getVerticesZ(), 0, n));
	}

	private static NpcPreviewMesh snapshot(Client client, NPCComposition form, Model model, boolean scaleDefinition)
	{
		if (model == null || model.getVerticesCount() < 3 || model.getFaceCount() == 0)
		{
			return null;
		}
		return new NpcPreviewMesh(client.getTextureProvider(), form, model, scaleDefinition);
	}

	private NpcPreviewMesh(TextureProvider textures, NPCComposition form, Model model, boolean scaleDefinition)
	{
		definition = form.getId();
		tiles = Math.max(1, form.getSize());
		boundingBox = model.useBoundingBox() || (scaleDefinition && tiles == 1);
		int vertices = model.getVerticesCount();
		x = Arrays.copyOf(model.getVerticesX(), vertices);
		y = Arrays.copyOf(model.getVerticesY(), vertices);
		z = Arrays.copyOf(model.getVerticesZ(), vertices);
		if (scaleDefinition)
		{
			float widthScale = form.getWidthScale() / 128f;
			float heightScale = form.getHeightScale() / 128f;
			for (int i = 0; i < vertices; i++)
			{
				x[i] *= widthScale;
				y[i] *= heightScale;
				z[i] *= widthScale;
			}
		}
		int faces = model.getFaceCount();
		a = Arrays.copyOf(model.getFaceIndices1(), faces);
		b = Arrays.copyOf(model.getFaceIndices2(), faces);
		c = Arrays.copyOf(model.getFaceIndices3(), faces);
		faceColors = new int[faces];
		int[] first = model.getFaceColors1(), middle = model.getFaceColors2(), last = model.getFaceColors3();
		short[] textureIds = model.getFaceTextures();
		byte[] transparency = model.getFaceTransparencies();
		for (int i = 0; i < faces; i++)
		{
			if (last[i] == -2)
			{
				continue;
			}
			int alpha = transparency == null ? 255 : 255 - Byte.toUnsignedInt(transparency[i]);
			int hsl = first[i];
			if (textures != null && textureIds != null && textureIds[i] != -1)
			{
				hsl = textures.getDefaultColor(Short.toUnsignedInt(textureIds[i]));
			}
			else if (last[i] >= 0 && middle != null)
			{
				int luminance = ((first[i] & 127) + (middle[i] & 127) + (last[i] & 127)) / 3;
				hsl = (hsl & ~127) | luminance;
			}
			faceColors[i] = (alpha << 24) | (hsl & 0xffff);
		}
	}

	// The scene worker converts the copied HSL values without reading any client-owned arrays.
	Color faceColor(int index)
	{
		int alpha = faceColors[index] & 0xff000000;
		if (alpha == 0) return null;
		short packed = (short) faceColors[index];
		float hue = (JagexColor.unpackHue(packed) + 0.5f) / 64;
		float saturation = (JagexColor.unpackSaturation(packed) + 0.5f) / 8;
		float light = JagexColor.unpackLuminance(packed) / 128f;
		float value = light + saturation * Math.min(light, 1 - light);
		int rgb = Color.HSBtoRGB(hue, value == 0 ? 0 : 2 * (1 - light / value), value);
		return new Color(alpha | (rgb & 0xffffff), true);
	}
}
