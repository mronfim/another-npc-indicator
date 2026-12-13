package com.anothernpcindicator;

import java.util.Comparator;
import net.runelite.api.EntityOps;
import net.runelite.api.NPCComposition;

/** Metadata copied from a resolved NPC definition for the sidebar. */
final class PreviewVariant
{
	static final PreviewVariant AUTOMATIC = new PreviewVariant(null, "Automatic", 0, false);
	static final Comparator<PreviewVariant> PREFERENCE = Comparator
		.comparingInt((PreviewVariant v) -> v.combatRank).reversed()
		.thenComparing(v -> !v.nearby)
		.thenComparingInt(v -> v.id);

	final Integer id;
	private final String label;
	private final int combatRank;
	private final boolean nearby;

	private PreviewVariant(Integer id, String label, int combatRank, boolean nearby)
	{
		this.id = id;
		this.label = label;
		this.combatRank = combatRank;
		this.nearby = nearby;
	}

	static PreviewVariant of(NPCComposition form, boolean nearby)
	{
		int level = form.getCombatLevel();
		String action = "";
		boolean attack = false;
		EntityOps ops = form.getOps();
		for (int i = 0; ops != null && i < ops.getNumOps(); i++)
		{
			String op = ops.getOp(i);
			if (op == null || op.isBlank()) continue;
			if (action.isEmpty()) action = op;
			if ("Attack".equalsIgnoreCase(op)) attack = true;
		}
		String detail = level > 0 ? "Level " + level : action;
		String label = "ID " + form.getId() + (detail.isEmpty() ? "" : " · " + detail);
		return new PreviewVariant(form.getId(), label, attack ? 2 : level > 0 ? 1 : 0, nearby);
	}

	static PreviewVariant idOnly(int id)
	{
		return new PreviewVariant(id, "ID " + id, 0, false);
	}

	@Override
	public String toString()
	{
		return label;
	}
}
