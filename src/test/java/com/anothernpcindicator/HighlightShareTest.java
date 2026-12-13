package com.anothernpcindicator;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

import static com.anothernpcindicator.HighlightColor.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HighlightShareTest
{
	private final Gson gson = TestJson.GSON;
	private final HighlightShare codec = new HighlightShare(gson);
	private final TagGroup cave = new TagGroup("sender-only", "Cave", false);
	private final TagGroup empty = new TagGroup("empty", "Empty", true);
	private final Map<String, TagGroup> groups = Map.of(cave.id, cave, empty.id, empty);
	private final Map<HighlightColor, Color> defaults = new EnumMap<>(HighlightColor.class);
	private final NameOutlines.Rule rule = new NameOutlines.Rule("Goblin", EnumSet.allOf(HighlightStyle.class));

	public HighlightShareTest()
	{
		AnotherNpcIndicatorConfig settings = new AnotherNpcIndicatorConfig() {};
		for (HighlightColor channel : HighlightColor.values())
		{
			defaults.put(channel, channel.defaultColor.apply(settings));
		}
		rule.groupId = cave.id;
		rule.visible = false;
		rule.overrides.put(SW_TILE_FILL, new Color(111, 42, 7, 16));
	}

	@Test
	public void differentDefaultsReproduceAppearanceWithoutChangingTheRecipientsProfile()
	{
		NameOutlines.Rule unnamed = new NameOutlines.Rule(NameOutlines.family("", 17), Color.PINK);
		unnamed.groupId = cave.id;
		String json = codec.encode(List.of(rule, unnamed), groups, defaults);
		assertFalse(json.contains("sender-only"));
		JsonObject root = gson.fromJson(json, JsonObject.class);
		assertFalse(root.has("defaults"));
		assertFalse(json.contains("\"overrides\""));
		assertEquals(1, root.getAsJsonArray("tags").get(1).getAsJsonObject().getAsJsonObject("colors").size());
		HighlightShare.Bundle bundle = codec.decode(json);
		assertTrue(bundle.rules.containsKey("\0" + 17));
		Map<HighlightColor, Color> recipient = new EnumMap<>(defaults);
		recipient.put(AREA_FILL, Color.GREEN);
		HighlightImport plan = new HighlightImport(bundle, Map.of(), Map.of(), recipient);
		assertEquals(2, plan.newGroups.size());
		assertEquals(2, plan.entries.size());
		HighlightImport.Entry entry = plan.entries.stream().filter(e -> e.incoming.name.equals("Goblin")).findFirst().get();
		assertEquals(HighlightImport.Status.NEW, entry.status);
		assertEquals(rule.enabled, entry.incoming.enabled);
		assertFalse(entry.incoming.visible);
		assertFalse(plan.groups.get(entry.incoming.groupId).visible);
		assertEquals(defaults.get(AREA_FILL), entry.incoming.overrides.get(AREA_FILL));
		assertEquals(rule.overrides.get(SW_TILE_FILL), entry.incoming.overrides.get(SW_TILE_FILL));
		assertEquals(defaults.get(CLICKBOX_BORDER), entry.incoming.overrides.get(CLICKBOX_BORDER));
		recipient.put(CLICKBOX_BORDER, Color.ORANGE);
		assertEquals(defaults.get(CLICKBOX_BORDER), entry.incoming.color(CLICKBOX_BORDER, recipient));
		assertEquals(Color.GREEN, recipient.get(AREA_FILL));
		assertEquals(1, rule.overrides.size());
		Map<String, NameOutlines.Rule> imported = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		plan.entries.forEach(e -> imported.put(e.incoming.name, e.incoming));
		HighlightImport second = new HighlightImport(bundle, imported, plan.groups, recipient);
		assertTrue(second.newGroups.isEmpty());
		assertTrue(second.entries.stream().allMatch(e -> e.status == HighlightImport.Status.IDENTICAL));
		NameOutlines storage = mock(NameOutlines.class);
		second.select(Set.of("Goblin"), false).applyBatch(storage, new LinkedHashSet<>(), 0);
		verifyNoInteractions(storage);
	}

	@Test
	public void conflictsAreOptInAndReuseLocalGroupAndConfigKeys()
	{
		NameOutlines.Rule local = new NameOutlines.Rule("gOBLIN", Color.YELLOW);
		TagGroup localCave = new TagGroup("local-only", "cAVE", true);
		Map<String, NameOutlines.Rule> localRules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		localRules.put(local.name, local);
		HighlightImport plan = new HighlightImport(codec.decode(codec.encode(List.of(rule), Map.of(cave.id, cave), defaults)),
			localRules, Map.of(localCave.id, localCave, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), defaults);
		assertTrue(plan.newGroups.isEmpty());
		assertEquals(List.of("cAVE"), plan.retainedVisibility);
		HighlightImport.Entry entry = plan.entries.get(0);
		assertEquals(HighlightImport.Status.CONFLICT, entry.status);
		NameOutlines storage = mock(NameOutlines.class);
		plan.select(Set.of(), false).applyBatch(storage, new LinkedHashSet<>(), 0);
		verifyNoInteractions(storage);
		HighlightImport.Selection selection = plan.select(Set.of(local.name), false);
		assertEquals(1, selection.replacements);
		selection.applyBatch(storage, new LinkedHashSet<>(List.of(local.name)), 0);
		verify(storage).save(entry.incoming);
		assertEquals(localCave.id, entry.incoming.groupId);
		assertEquals(local.name, entry.incoming.name);
		assertTrue(local.visible);
	}

	@Test
	public void clipboardRoundTripRestoresDraggedOrderIncludingUngroupedAndEmptyGroups()
	{
		TagGroup last = new TagGroup("a", "Arena", true);
		Map<String, TagGroup> source = new LinkedHashMap<>();
		for (TagGroup group : List.of(cave, TagGroup.UNGROUPED, empty, last)) source.put(group.id, group);
		NameOutlines.Rule yama = new NameOutlines.Rule("Yama", Color.PINK);
		yama.groupId = cave.id;
		NameOutlines.Rule id = new NameOutlines.Rule(NameOutlines.definition(42), Color.GREEN);
		id.groupId = last.id;
		NameOutlines.Rule rat = new NameOutlines.Rule("Rat", Color.YELLOW);
		String json = codec.encode(List.of(id, yama, rat, rule), source, defaults);
		HighlightShare.Bundle bundle = codec.decode(json);
		List<String> order = List.of("Yama", "Goblin", "Rat", id.name);
		assertEquals(order, List.copyOf(bundle.rules.keySet()));
		assertEquals(List.of("Cave", "Ungrouped", "Empty", "Arena"), List.copyOf(bundle.groups.keySet()));

		ConfigManager profile = mock(ConfigManager.class);
		Map<String, String> config = new LinkedHashMap<>();
		doAnswer(call -> config.put(call.getArgument(1), call.getArgument(2)))
			.when(profile).setConfiguration(eq(NameOutlines.GROUP), anyString(), anyString());
		when(profile.getConfiguration(eq(NameOutlines.GROUP), anyString())).thenAnswer(call -> config.get(call.getArgument(1)));
		when(profile.getConfigurationKeys(NameOutlines.GROUP + "." + NameOutlines.PREFIX)).thenAnswer(call ->
			config.keySet().stream().filter(key -> key.startsWith(NameOutlines.PREFIX))
				.map(key -> NameOutlines.GROUP + "." + key).collect(Collectors.toList()));
		NameOutlines store = new NameOutlines(profile, gson);
		HighlightImport plan = new HighlightImport(bundle, store.load(), store.loadGroups(), defaults);
		HighlightImport.Selection all = plan.select(bundle.rules.keySet(), true);
		assertEquals(3, all.addedGroups);
		all.applyBatch(store, new LinkedHashSet<>(), 0);

		NameOutlines restored = new NameOutlines(profile, gson);
		assertEquals(order, restored.loadTagOrder());
		Map<String, NameOutlines.Rule> tags = restored.load();
		List<NameOutlines.Rule> ordered = order.stream().map(tags::get).collect(Collectors.toList());
		assertEquals(json, codec.encode(ordered, restored.loadGroups(), defaults));
		HighlightImport repeat = new HighlightImport(bundle, tags, restored.loadGroups(), defaults);
		assertTrue(repeat.select(bundle.rules.keySet(), true).isEmpty());
	}

	@Test
	public void olderInterleavedExportsKeepFirstSpellingAndOrderWithinEachGroup()
	{
		TagGroup arena = new TagGroup("arena", "Arena", true);
		Map<String, TagGroup> source = new LinkedHashMap<>();
		source.put(cave.id, cave);
		source.put(arena.id, arena);
		NameOutlines.Rule first = new NameOutlines.Rule("Zulrah", Color.BLUE);
		first.groupId = cave.id;
		NameOutlines.Rule other = new NameOutlines.Rule("Bat", Color.GREEN);
		other.groupId = arena.id;
		JsonObject json = gson.fromJson(codec.encode(List.of(first, rule, other), source, defaults), JsonObject.class);
		JsonObject duplicate = json.getAsJsonArray("groups").get(0).getAsJsonObject().deepCopy();
		duplicate.addProperty("name", "CAVE");
		json.getAsJsonArray("groups").add(duplicate);
		JsonArray tags = json.getAsJsonArray("tags");
		tags.get(0).getAsJsonObject().addProperty("group", "cave");
		tags.add(tags.remove(1)); // Zulrah, Bat, Goblin
		HighlightShare.Bundle bundle = codec.decode(json.toString());
		assertEquals(List.of("Cave", "Arena"), List.copyOf(bundle.groups.keySet()));
		HighlightImport plan = new HighlightImport(bundle, Map.of(), Map.of(), defaults);
		assertEquals(List.of("Zulrah", "Goblin", "Bat"), plan.entries.stream()
			.map(e -> e.incoming.name).collect(Collectors.toList()));
		duplicate.addProperty("visible", true);
		invalid(json.toString());
	}

	@Test
	public void checkedRowsAppendInSourceOrderAndSkippedGroupsAreNotCreated()
	{
		TagGroup skipped = new TagGroup("x", "Skipped", true);
		Map<String, TagGroup> source = new LinkedHashMap<>();
		for (TagGroup group : List.of(cave, empty, skipped)) source.put(group.id, group);
		NameOutlines.Rule bat = new NameOutlines.Rule("Bat", Color.YELLOW);
		bat.groupId = cave.id;
		NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.BLACK);
		cow.groupId = skipped.id;
		NameOutlines.Rule rat = new NameOutlines.Rule("Rat", Color.PINK);
		rat.groupId = cave.id;
		HighlightShare.Bundle bundle = codec.decode(codec.encode(List.of(rat, cow, rule, bat), source, defaults));
		NameOutlines.Rule mine = new NameOutlines.Rule("Goblin", Color.WHITE);
		TagGroup first = new TagGroup("z", "Zulrah", true);
		Map<String, TagGroup> local = new LinkedHashMap<>();
		local.put(first.id, first);
		local.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		HighlightImport plan = new HighlightImport(bundle, Map.of(mine.name, mine), local, defaults);
		NameOutlines storage = mock(NameOutlines.class);
		Set<String> order = new LinkedHashSet<>(List.of("Goblin", "Guard"));
		plan.select(Set.of(), false).applyBatch(storage, order, 0);
		verifyNoInteractions(storage);
		assertEquals(1, plan.emptyGroups.size());
		assertEquals("Empty", plan.emptyGroups.get(0).name);
		HighlightImport.Selection selection = plan.select(new LinkedHashSet<>(List.of("Bat", "Goblin", "Rat")), false);
		assertEquals(1, selection.addedGroups);
		assertEquals(1, selection.replacements);
		assertEquals(List.of("Zulrah", "Ungrouped", "Cave"), selection.groups.values().stream()
			.map(group -> group.name).collect(Collectors.toList()));
		selection.applyBatch(storage, order, 0);
		verify(storage).saveTagOrder(List.of("Guard", "Rat", "Goblin", "Bat"));
		verify(storage, times(3)).save(any());
		verify(storage, never()).save(argThat(r -> r.name.equals("Cow")));
		assertEquals(List.of("Zulrah", "Ungrouped", "Empty"), plan.select(Set.of(), true).groups.values().stream()
			.map(group -> group.name).collect(Collectors.toList()));
	}

	@Test
	public void replacingATagInItsCurrentGroupKeepsItsPositionAndLocalVisibility()
	{
		TagGroup local = new TagGroup("local", "cAVE", true);
		NameOutlines.Rule mine = new NameOutlines.Rule("Goblin", Color.RED);
		mine.groupId = local.id;
		NameOutlines.Rule addition = new NameOutlines.Rule("Bat", Color.GREEN);
		addition.groupId = cave.id;
		HighlightShare.Bundle bundle = codec.decode(codec.encode(List.of(addition, rule), Map.of(cave.id, cave), defaults));
		HighlightImport plan = new HighlightImport(bundle, Map.of(mine.name, mine), Map.of(local.id, local), defaults);
		NameOutlines storage = mock(NameOutlines.class);
		Set<String> order = new LinkedHashSet<>(List.of("Goblin", "Rat"));
		plan.select(bundle.rules.keySet(), false).applyBatch(storage, order, 0);
		verify(storage).saveTagOrder(List.of("Goblin", "Rat", "Bat"));
		verify(storage, never()).saveGroups(any());
		assertTrue(plan.groups.get(local.id).visible);
	}

	@Test
	public void validatesTheWholeShareAndCoalescesOnlyIdenticalRepeatedSelectors()
	{
		String valid = codec.encode(List.of(rule), groups, defaults);
		JsonObject root = gson.fromJson(valid, JsonObject.class);
		JsonObject duplicate = gson.fromJson(root.getAsJsonArray("tags").get(0).toString(), JsonObject.class);
		duplicate.addProperty("name", "GOBLIN");
		root.getAsJsonArray("tags").add(duplicate);
		assertEquals(1, codec.decode(root.toString()).rules.size());
		duplicate.addProperty("visible", true);
		invalid(root.toString());
		invalid(valid.replace("\"version\":3", "\"version\":5"));
		invalid(valid.replace("\"version\":3", "\"version\":0,\"version\":3"));
		invalid(valid.replace("\"styles\":[", "\"styles\":[\"MISSING_STYLE\","));
		invalid(valid.replace("\"group\":\"Cave\"", "\"group\":\"Unknown\""));
		invalid(valid.replace("#106F2A07", "#zz"));
		invalid(valid + " trailing");
		invalid("{\"x\":[[[[[[[[[[[[[]]]]]]]]]]]]]}");
	}

	@Test
	public void selectingIdsRoundTripsAndChangingWhichIdsMatchIsAnImportConflict()
	{
		NameOutlines.Rule local = rule.copyAs(rule.name);
		String broad = codec.encode(List.of(rule), groups, defaults);
		assertTrue(broad.contains("\"version\":3"));
		assertNull(codec.decode(broad).rules.get(rule.name).includedIds());
		rule.setIncludedIds(Set.of(15, 13));
		String json = codec.encode(List.of(rule), groups, defaults);
		assertTrue(json.contains("\"version\":4"));
		assertTrue(json.contains("\"includedIds\":[13,15]"));
		HighlightShare.Bundle bundle = codec.decode(json);
		assertEquals(Set.of(13, 15), bundle.rules.get(rule.name).includedIds());
		Map<String, NameOutlines.Rule> existing = Map.of(local.name, local);
		HighlightImport conflict = new HighlightImport(bundle, existing, groups, defaults);
		assertEquals(HighlightImport.Status.CONFLICT, conflict.entries.get(0).status);
		assertTrue(conflict.select(Set.of(), false).isEmpty());
		local.setIncludedIds(Set.of(13, 15));
		assertEquals(HighlightImport.Status.IDENTICAL, new HighlightImport(bundle, existing, groups, defaults).entries.get(0).status);
		rule.setIncludedIds(Set.of());
		assertEquals(Set.of(), codec.decode(codec.encode(List.of(rule), groups, defaults)).rules.get(rule.name).includedIds());
		invalid(json.replace("\"version\":4", "\"version\":3"));
		invalid(json.replace("\"name\":\"Goblin\"", "\"definitionId\":13"));
		invalid(json.replace("[13,15]", "[-1]"));
		invalid(json.replace("[13,15]", "[13.5]"));
	}

	@Test
	public void olderSharesResolveTheirDefaultsOnTheTagAndNewSharesNeedTheirOwnColors()
	{
		NameOutlines.Rule named = new NameOutlines.Rule("Guard", EnumSet.of(HighlightStyle.TRUE_TILE));
		named.groupId = cave.id;
		named.overrides.put(OUTLINE_BORDER, Color.YELLOW); // remembered on a disabled layer
		named.changeColor(TILE_FILL, Color.RED, false); // uncommitted picker state
		JsonObject root = gson.fromJson(codec.encode(List.of(named), groups, defaults), JsonObject.class);
		JsonObject tag = root.getAsJsonArray("tags").get(0).getAsJsonObject();
		JsonObject colors = tag.getAsJsonObject("colors");
		assertEquals(3, colors.size());
		assertEquals(HighlightShare.hex(defaults.get(TILE_FILL)), colors.get("TILE_FILL").getAsString());
		assertEquals("#FFFFFF00", colors.get("OUTLINE_BORDER").getAsString());
		JsonObject palette = new JsonObject();
		palette.add("TILE_FILL", colors.remove("TILE_FILL"));
		root.add("defaults", palette);
		invalid(root.toString());
		tag.add("overrides", tag.remove("colors"));
		for (int version : new int[]{1, 2})
		{
			root.addProperty("version", version);
			NameOutlines.Rule restored = codec.decode(root.toString()).rules.get("Guard");
			assertEquals(defaults.get(TILE_FILL), restored.overrides.get(TILE_FILL));
			assertEquals(Color.YELLOW, restored.overrides.get(OUTLINE_BORDER));
		}
	}

	private void invalid(String input)
	{
		try
		{
			codec.decode(input);
			fail("Expected invalid import");
		}
		catch (IllegalArgumentException expected)
		{
			assertNotNull(expected.getMessage());
		}
	}
}
