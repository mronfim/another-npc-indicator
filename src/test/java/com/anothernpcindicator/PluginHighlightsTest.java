package com.anothernpcindicator;

import java.awt.Color;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.NPCComposition;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.npchighlight.NpcIndicatorsConfig;
import org.junit.Before;
import org.junit.Test;

import static com.anothernpcindicator.HighlightColor.*;
import static com.anothernpcindicator.HighlightStyle.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PluginHighlightsTest
{
	private final ConfigManager config = mock(ConfigManager.class);
	private final Client client = mock(Client.class);
	private NpcDirectory directory;

	@Before
	public void buildDirectory()
	{
		IndexDataBase index = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(index);
		when(index.getFileIds(9)).thenReturn(new int[]{11, 12, 14, 16});
		for (int id : new int[]{11, 12, 14, 16})
		{
			NPCComposition definition = mock(NPCComposition.class);
			when(definition.getName()).thenReturn(id == 16 ? "Cow" : id == 14 ? "Guard dog" : "Guard");
			when(client.getNpcDefinition(id)).thenReturn(definition);
		}
		directory = NpcDirectory.open(client);
		assertTrue(directory.buildNextBatch(client));
	}

	@Test
	public void wildcardExpansionReadsOnlyTheCapturedCacheAndSettings()
	{
		String group = PluginHighlights.Source.BETTER.group;
		when(config.getConfiguration(group, "tileNames")).thenReturn("Guard*");
		when(config.getConfiguration(group, "outlineIds")).thenReturn("11");
		var work = new PluginHighlights(PluginHighlights.Source.BETTER, config, directory, client).prepare();
		clearInvocations(client, config);
		HighlightShare.Bundle bundle = work.get();
		verifyNoInteractions(client, config);
		assertEquals(Set.of("Guard", "Guard dog", NameOutlines.definition(11)), bundle.rules.keySet());
		assertEquals(EnumSet.of(OUTLINE, TILE), bundle.rules.get(NameOutlines.definition(11)).enabled);
	}

	@Test
	public void betterCombinesStylesBySelectorAndPreservesIdPriorityAndAlpha()
	{
		String group = PluginHighlights.Source.BETTER.group;
		when(config.getConfiguration(group, "tileNames")).thenReturn("guard*:#40123456,guard:1,One\\, Two");
		when(config.getConfiguration(group, "tileIds")).thenReturn("11:2,invalid");
		when(config.getConfiguration(group, "outlineNames")).thenReturn("GUARD");
		when(config.getConfiguration(group, "areaNames")).thenReturn("guard");
		when(config.getConfiguration(group, "trueTileNames")).thenReturn("guard");
		when(config.getConfiguration(group, "trueTileHighlight")).thenReturn("false");
		when(config.getConfiguration(group, "globalTileColor", Color.class)).thenReturn(Color.YELLOW);
		when(config.getConfiguration(group, "presetFillColor2", Color.class)).thenReturn(new Color(0x17234567, true));
		HighlightShare.Bundle bundle = new PluginHighlights(PluginHighlights.Source.BETTER, config, directory, client).prepare().get();
		assertEquals(4, bundle.rules.size());
		NameOutlines.Rule guard = bundle.rules.get("GUARD"); // First spelling, merged across styles.
		assertEquals(new Color(0x40123456, true), guard.overrides.get(MOVING_TILE_FILL));
		assertEquals(new Color(0x123456), guard.overrides.get(MOVING_TILE_BORDER));
		assertEquals(new Color(0, 255, 255, 50), guard.overrides.get(AREA_FILL));
		assertFalse(guard.enabled.contains(TRUE_TILE));
		assertEquals(Color.YELLOW, guard.overrides.get(TILE_BORDER));
		assertEquals(Color.YELLOW, bundle.rules.get("One, Two").overrides.get(MOVING_TILE_BORDER));
		NameOutlines.Rule id = bundle.rules.get(NameOutlines.definition(11));
		assertEquals("Guard · ID 11", id.label());
		assertEquals(EnumSet.of(OUTLINE, TILE, AREA), id.enabled);
		assertEquals(new Color(0x25C54F), id.overrides.get(MOVING_TILE_BORDER));
		assertEquals(new Color(0x17234567, true), id.overrides.get(MOVING_TILE_FILL));
		assertEquals(Color.CYAN, id.overrides.get(OUTLINE_BORDER));
		assertTrue(bundle.notes.stream().anyMatch(note -> note.contains("invalid")));

		Map<String, TagGroup> localGroups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		NameOutlines.Rule mine = new NameOutlines.Rule("Guard", Color.RED);
		Map<String, NameOutlines.Rule> saved = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		saved.put(mine.name, mine);
		HighlightImport first = new HighlightImport(bundle, saved, localGroups, Map.of());
		NameOutlines storage = mock(NameOutlines.class);
		HighlightImport.Selection selected = first.select(Set.of(id.name, "Guard dog", "One, Two"), false);
		assertEquals(3, selected.entries.size());
		selected.applyBatch(storage, new LinkedHashSet<>(List.of(mine.name)), 0);
		verify(storage, times(3)).save(any());
		verify(storage, never()).save(argThat(tag -> tag.name.equalsIgnoreCase("Guard")));
		Map<String, NameOutlines.Rule> imported = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		first.entries.forEach(entry -> imported.put(entry.incoming.name, entry.incoming));
		HighlightImport again = new HighlightImport(bundle, imported, first.groups, Map.of());
		assertTrue(again.newGroups.isEmpty());
		assertTrue(again.entries.stream().allMatch(e -> e.status == HighlightImport.Status.IDENTICAL));
		assertTrue(again.select(bundle.rules.keySet(), true).isEmpty());
		verify(config, never()).setConfiguration(anyString(), anyString(), any());
		verify(config, never()).unsetConfiguration(anyString(), anyString());
	}

	@Test
	public void indicatorsIdOverridesOnlyModifySavedNames()
	{
		NpcIndicatorsConfig settings = mock(NpcIndicatorsConfig.class, CALLS_REAL_METHODS);
		when(config.getConfig(NpcIndicatorsConfig.class)).thenReturn(settings);
		when(settings.getNpcToHighlight()).thenReturn("Guard*");
		when(settings.highlightTrueTile()).thenReturn(true);
		String group = PluginHighlights.Source.INDICATORS.group;
		when(config.getConfigurationKeys(group + ".tagstyle_")).thenReturn(List.of(group + ".tagstyle_11"));
		when(config.getConfigurationKeys(group + ".highlightcolor_")).thenReturn(List.of(group + ".highlightcolor_11", group + ".highlightcolor_16"));
		when(config.getConfiguration(group, "highlightcolor_11", Color.class)).thenReturn(Color.RED);
		when(config.getConfiguration(group, "tagstyle_11")).thenReturn("swtruetile");
		HighlightShare.Bundle bundle = new PluginHighlights(PluginHighlights.Source.INDICATORS, config, directory, client).prepare().get();
		assertEquals(Set.of("Guard", "Guard dog", NameOutlines.definition(11)), bundle.rules.keySet());
		assertEquals(EnumSet.of(HULL, TRUE_TILE), bundle.rules.get("Guard").enabled);
		NameOutlines.Rule id = bundle.rules.get(NameOutlines.definition(11));
		assertEquals(EnumSet.of(SW_TRUE_TILE), id.enabled);
		assertEquals(Color.RED, id.overrides.get(SW_TRUE_TILE_BORDER));
		assertEquals(settings.fillColor(), id.overrides.get(SW_TRUE_TILE_FILL));
		verify(config, never()).setConfiguration(anyString(), anyString(), any());
		verify(config, never()).unsetConfiguration(anyString(), anyString());
	}
}
