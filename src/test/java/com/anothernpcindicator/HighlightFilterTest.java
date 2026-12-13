package com.anothernpcindicator;

import java.awt.Color;
import java.util.Map;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.NpcID;
import org.junit.Test;

import static org.junit.Assert.*;

public class HighlightFilterTest
{
	@Test
	public void numericSearchUsesSelectorsAndRespectsExcludedVariants()
	{
		HighlightFilter combat = new HighlightFilter(" 0" + NpcID.YAMA + " ");
		Map<Integer, Set<String>> names = Map.of(NpcID.YAMA, Set.of("Yama"), NpcID.YAMA_THRONE_OCCUPIED, Set.of("Yama"));
		NameOutlines.Rule yama = new NameOutlines.Rule("YAMA", Color.PINK);
		yama.previewId = NpcID.YAMA_THRONE_OCCUPIED;
		assertTrue(combat.matches(new HighlightsPanel.Row(yama), names));
		yama.setIncludedIds(Set.of(NpcID.YAMA));
		assertTrue(combat.matches(new HighlightsPanel.Row(yama), Map.of()));
		HighlightFilter throne = new HighlightFilter(Integer.toString(NpcID.YAMA_THRONE_OCCUPIED));
		assertFalse(throne.matches(new HighlightsPanel.Row(yama), names));
		yama.setIncludedIds(Set.of());
		assertFalse(combat.matches(new HighlightsPanel.Row(yama), names));
		IndividualTag spawn = new IndividualTag(NpcID.YAMA, NpcID.YAMA_THRONE_OCCUPIED, false, new WorldPoint(3200, 3200, 0));
		assertTrue(combat.matches(row(spawn.key()), Map.of()));
		assertFalse(throne.matches(row(spawn.key()), names));
		assertFalse(new HighlightFilter("3200").matches(row(spawn.key()), Map.of()));
		assertTrue(combat.matches(row(NameOutlines.family("", NpcID.YAMA)), Map.of()));
		assertFalse(combat.matches(row(NameOutlines.definition(NpcID.YAMA_THRONE_OCCUPIED)), names));
	}

	@Test
	public void textSearchFindsPartialNamesAndIdsWithoutSavedDisplayNames()
	{
		HighlightFilter filter = new HighlightFilter(" AmA ");
		assertTrue(filter.matches(row("Yama"), Map.of()));
		assertTrue(filter.matches(row(NameOutlines.definition(NpcID.YAMA)), Map.of(NpcID.YAMA, Set.of("Yama"))));
		assertFalse(filter.matches(row("Guard"), Map.of()));
		assertTrue(new HighlightFilter("wAr").containsText("God Wars"));
		assertFalse(new HighlightFilter("99999999999999999").matches(row("Yama"), Map.of()));
	}

	private static HighlightsPanel.Row row(String key)
	{
		return new HighlightsPanel.Row(new NameOutlines.Rule(key, Color.BLUE));
	}
}
