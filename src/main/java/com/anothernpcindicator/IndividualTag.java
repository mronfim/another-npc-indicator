package com.anothernpcindicator;

import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;

/** A saved observation of a spawn. Actor slots are hints, local to each world. */
final class IndividualTag
{
	static final String PREFIX = "\2";
	final int definition;
	final int slot;
	final boolean instance;
	final WorldPoint anchor;

	IndividualTag(int definition, int slot, boolean instance, WorldPoint anchor)
	{
		if (definition < 0 || slot < 0 || slot > 65535 || anchor.getPlane() < 0 || anchor.getPlane() > 3
			|| anchor.getX() < 0 || anchor.getX() > 16383 || anchor.getY() < 0 || anchor.getY() > 16383)
		{
			throw new IllegalArgumentException("Invalid individual NPC location or ID.");
		}
		this.definition = definition;
		this.slot = slot;
		this.instance = instance;
		this.anchor = anchor;
	}

	static int baseId(NPC npc)
	{
		NPCComposition base = npc.getComposition();
		return base == null ? npc.getId() : base.getId();
	}

	static WorldPoint location(NPC npc)
	{
		WorldView view = npc.getWorldView();
		if (view.isInstance())
		{
			return npc.getLocalLocation() == null ? null
				: WorldPoint.fromLocalInstance(view.getScene(), npc.getLocalLocation(), view.getPlane());
		}
		return npc.getWorldLocation();
	}

	String key()
	{
		return PREFIX + definition + "," + slot + "," + (instance ? 1 : 0) + "," + anchor.getX() + "," + anchor.getY() + "," + anchor.getPlane();
	}

	static IndividualTag parse(String key)
	{
		if (!key.startsWith(PREFIX))
		{
			return null;
		}
		String[] parts = key.substring(1).split(",", -1);
		if (parts.length != 6 || !("1".equals(parts[2]) || "0".equals(parts[2])))
		{
			throw new IllegalArgumentException("Invalid individual NPC selector.");
		}
		return new IndividualTag(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), "1".equals(parts[2]),
			new WorldPoint(Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), Integer.parseInt(parts[5])));
	}
}
