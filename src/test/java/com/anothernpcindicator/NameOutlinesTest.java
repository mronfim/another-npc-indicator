package com.anothernpcindicator;

import com.google.gson.Gson;
import java.awt.Color;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

import static com.anothernpcindicator.HighlightColor.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NameOutlinesTest
{
	@Test
	public void legacyGroupTabsPreserveMembershipAndDoNotMergeDistinctFoldersOnExport()
	{
		ConfigManager profile = mock(ConfigManager.class);
		Gson gson = TestJson.GSON;
		when(profile.getConfiguration(NameOutlines.GROUP, NameOutlines.GROUPS_KEY)).thenReturn(
			"[{\"id\":\"a\",\"name\":\"God\\tWars\",\"visible\":false},{\"id\":\"b\",\"name\":\"God Wars\",\"visible\":true}]");
		Map<String, TagGroup> groups = new NameOutlines(profile, gson).loadGroups();
		assertEquals("God Wars (2)", groups.get("a").name);
		assertEquals("God Wars", groups.get("b").name);
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.BLUE);
		guard.groupId = "a";
		HighlightShare codec = new HighlightShare(gson);
		HighlightShare.Bundle result = codec.decode(codec.encode(List.of(guard), groups, Map.of()));
		assertEquals("God Wars (2)", result.rules.get("Guard").groupId);
		assertFalse(result.groups.get("God Wars (2)").visible);
		assertTrue(result.groups.get("God Wars").visible);
	}

	@Test
	public void savedGuardSelectorsSurviveProfileStorageAndSharingSeparately()
	{
		ConfigManager profile = mock(ConfigManager.class);
		Map<String, String> config = new HashMap<>();
		String group = NameOutlines.GROUP;
		doAnswer(call -> config.put(call.getArgument(1), call.getArgument(2)))
			.when(profile).setConfiguration(eq(group), anyString(), anyString());
		when(profile.getConfiguration(eq(group), anyString())).thenAnswer(call -> config.get(call.getArgument(1)));
		when(profile.getConfigurationKeys(group + "." + NameOutlines.PREFIX)).thenAnswer(call ->
			config.keySet().stream().map(key -> group + "." + key).collect(Collectors.toList()));
		NameOutlines store = new NameOutlines(profile, TestJson.GSON);
		String one = new IndividualTag(13, 42, false, new WorldPoint(3220, 3410, 0)).key();
		for (String key : List.of("Guard", NameOutlines.definition(13), NameOutlines.family("", 13), one))
		{
			NameOutlines.Rule rule = new NameOutlines.Rule(key, Color.PINK);
			rule.npcName = "Guard";
			if (rule.byName())
			{
				rule.previewId = 13;
				rule.setIncludedIds(Set.of(14, 15));
			}
			store.save(rule);
		}
		Map<String, NameOutlines.Rule> restored = new NameOutlines(profile, TestJson.GSON).load();
		assertEquals(4, restored.size());
		assertEquals(Integer.valueOf(13), restored.get("Guard").previewId);
		assertEquals(Set.of(14, 15), restored.get("Guard").includedIds());
		assertNull(restored.get("Guard").copyAs(one).includedIds());
		assertEquals("Guard · ID 13", restored.get(NameOutlines.definition(13)).label());
		HighlightShare share = new HighlightShare(TestJson.GSON);
		HighlightShare.Bundle copy = share.decode(share.encode(restored.values(), store.loadGroups(), Map.of()));
		assertEquals(restored.keySet(), copy.rules.keySet());
		assertNull(copy.rules.get("Guard").previewId);
		assertEquals(Set.of(14, 15), copy.rules.get("Guard").includedIds());
		assertEquals("Guard", copy.rules.get(one).npcName);
		assertEquals(42, copy.rules.get(one).individual.slot);
		assertEquals(Color.PINK, copy.rules.get(one).overrides.get(OUTLINE_BORDER));
		NameOutlines.Rule guard = restored.get("Guard");
		guard.setIncludedIds(Set.of());
		store.save(guard);
		assertEquals(Set.of(), store.load().get("Guard").includedIds());
		guard.setIncludedIds(null);
		store.save(guard);
		assertNull(store.load().get("Guard").includedIds());
	}

	@Test
	public void reloadsGroupMembershipVisibilityAndEmptyGroupsAlongsideArgbColors()
	{
		ConfigManager profile = mock(ConfigManager.class);
		Map<String, String> config = new HashMap<>();
		String group = NameOutlines.GROUP;
		doAnswer(call -> config.put(call.getArgument(1), call.getArgument(2)))
			.when(profile).setConfiguration(eq(group), anyString(), anyString());
		when(profile.getConfiguration(eq(group), anyString())).thenAnswer(call -> config.get(call.getArgument(1)));
		when(profile.getConfigurationKeys(group + "." + NameOutlines.PREFIX))
			.thenReturn(List.of(group + ".nameOutlineV1_R29ibGlu"));
		NameOutlines store = new NameOutlines(profile, TestJson.GSON);
		TagGroup cave = new TagGroup("cave", "Cave", false);
		TagGroup empty = new TagGroup("bank", "Bank", true);
		store.saveGroups(Map.of(cave.id, cave, empty.id, empty));
		Color translucent = new Color(16, 60, 200, 87);
		NameOutlines.Rule goblin = new NameOutlines.Rule("Goblin", translucent);
		goblin.groupId = cave.id;
		store.save(goblin);

		NameOutlines restarted = new NameOutlines(profile, TestJson.GSON);
		Map<String, TagGroup> groups = restarted.loadGroups();
		NameOutlines.Rule loaded = restarted.load().get("Goblin");
		assertTrue(groups.containsKey(TagGroup.UNGROUPED.id));
		assertEquals("Bank", groups.get(empty.id).name);
		assertEquals("Cave", TagGroup.forRule(groups, loaded).name);
		assertFalse(TagGroup.forRule(groups, loaded).visible);
		assertTrue(loaded.visible);
		assertEquals(translucent, loaded.overrides.get(OUTLINE_BORDER));

		Map<String, TagGroup> reordered = new LinkedHashMap<>();
		reordered.put(empty.id, empty);
		reordered.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		reordered.put(cave.id, cave);
		List<String> tags = List.of("Goblin", NameOutlines.definition(23), "Guard", NameOutlines.family("", 25));
		store.saveGroups(reordered);
		store.saveTagOrder(tags);
		assertEquals(List.copyOf(reordered.keySet()), List.copyOf(restarted.loadGroups().keySet()));
		assertEquals(tags, restarted.loadTagOrder());
		config.put(NameOutlines.ORDER_KEY, "{");
		assertTrue(restarted.loadTagOrder().isEmpty());
	}

	@Test
	public void versionTwoCustomTileKeepsItsTintAndResetsOnlyOneChannelAcrossRestarts()
	{
		ConfigManager profile = mock(ConfigManager.class);
		String key = "nameOutlineV1_R29ibGlu";
		String group = NameOutlines.GROUP;
		Color oldBorder = new Color(170, 56, 217, 120);
		AtomicReference<String> value = new AtomicReference<>(
			"{\"version\":2,\"visible\":false,\"enabled\":[\"TRUE_TILE\"],\"colors\":{\"OUTLINE\":"
				+ Color.BLUE.getRGB() + ",\"TRUE_TILE\":" + oldBorder.getRGB() + "}}");
		when(profile.getConfigurationKeys(group + "." + NameOutlines.PREFIX)).thenReturn(List.of(group + "." + key));
		when(profile.getConfiguration(group, key)).thenAnswer(call -> value.get());
		doAnswer(call -> { value.set(call.getArgument(2)); return null; })
			.when(profile).setConfiguration(eq(group), eq(key), anyString());

		NameOutlines store = new NameOutlines(profile, TestJson.GSON);
		NameOutlines.Rule rule = store.load().get("Goblin");
		assertFalse(rule.visible);
		assertEquals(EnumSet.of(HighlightStyle.TRUE_TILE), rule.enabled);
		assertEquals(Color.BLUE, rule.overrides.get(OUTLINE_BORDER));
		assertEquals(oldBorder, rule.overrides.get(TILE_BORDER));
		assertEquals(new Color(170, 56, 217, 20), rule.overrides.get(TILE_FILL));

		// Saving a border reset during a fill preview must preserve the last committed fill.
		rule.changeColor(TILE_FILL, Color.BLACK, false);
		rule.changeColor(TILE_BORDER, null, true);
		store.save(rule);
		NameOutlines.Rule restored = new NameOutlines(profile, TestJson.GSON).load().get("Goblin");
		assertFalse(restored.overrides.containsKey(TILE_BORDER));
		assertEquals(Color.RED, restored.color(TILE_BORDER, Map.of(TILE_BORDER, Color.RED)));
		assertEquals(new Color(170, 56, 217, 20), restored.overrides.get(TILE_FILL));
		assertEquals(Color.BLUE, restored.overrides.get(OUTLINE_BORDER));

		Color customFill = new Color(20, 90, 210, 73);
		restored.changeColor(TILE_FILL, customFill, true);
		store.save(restored);
		NameOutlines.Rule edited = store.load().get("Goblin");
		assertEquals(customFill, edited.overrides.get(TILE_FILL));
		assertFalse(edited.overrides.containsKey(TILE_BORDER));
	}

	@Test
	public void legacyOutlineKeepsItsKeyColorAndOpacityAcrossEditsAndRestarts()
	{
		ConfigManager profile = mock(ConfigManager.class);
		String name = "Dr. Jekyll, Jr.";
		String key = "nameOutlineV1_RHIuIEpla3lsbCwgSnIu";
		Color original = new Color(91, 32, 203, 117);
		AtomicReference<String> value = new AtomicReference<>(Integer.toString(original.getRGB()));
		String prefix = NameOutlines.GROUP + ".";
		when(profile.getConfigurationKeys(prefix + NameOutlines.PREFIX))
			.thenReturn(List.of(prefix + NameOutlines.PREFIX + "!", prefix + key));
		when(profile.getConfiguration(NameOutlines.GROUP, key)).thenAnswer(call -> value.get());
		when(profile.getConfiguration(NameOutlines.GROUP, key, Color.class)).thenReturn(original);
		doAnswer(call -> { value.set(call.getArgument(2)); return null; })
			.when(profile).setConfiguration(eq(NameOutlines.GROUP), eq(key), anyString());

		NameOutlines store = new NameOutlines(profile, TestJson.GSON);
		Map<String, NameOutlines.Rule> restored = store.load();
		assertEquals(1, restored.size());
		NameOutlines.Rule rule = restored.get("dr. jekyll, jr.");
		assertEquals(name, rule.name);
		assertEquals(TagGroup.UNGROUPED.id, rule.groupId);
		assertEquals(original, rule.overrides.get(OUTLINE_BORDER));
		assertTrue(rule.visible);
		assertEquals(EnumSet.of(HighlightStyle.OUTLINE), rule.enabled);
		assertFalse(restored.containsKey("Dr. Jekyll"));

		Color tile = new Color(50, 160, 220, 180);
		rule.overrides.put(TILE_BORDER, tile);
		rule.enabled.add(HighlightStyle.TRUE_TILE);
		rule.visible = false;
		store.save(rule);
		NameOutlines restarted = new NameOutlines(profile, TestJson.GSON);
		rule = restarted.load().get(name);
		assertFalse(rule.visible);
		assertEquals(EnumSet.of(HighlightStyle.OUTLINE, HighlightStyle.TRUE_TILE), rule.enabled);
		assertEquals(original, rule.overrides.get(OUTLINE_BORDER));
		assertEquals(tile, rule.overrides.get(TILE_BORDER));

		rule.enabled.clear();
		restarted.save(rule);
		NameOutlines.Rule empty = restarted.load().get(name);
		assertTrue(empty.enabled.isEmpty());
		assertEquals(rule.overrides, empty.overrides);
		restarted.remove(empty.name);
		verify(profile).unsetConfiguration(NameOutlines.GROUP, key);
	}
}
