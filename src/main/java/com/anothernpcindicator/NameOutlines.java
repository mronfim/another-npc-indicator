package com.anothernpcindicator;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.inject.Inject;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;

final class NameOutlines
{
	static final String GROUP = "anothernpcindicator";
	static final String PREFIX = "nameOutlineV1_";
	static final String GROUPS_KEY = "tagGroupsV1";
	static final String ORDER_KEY = "tagOrderV1";
	private final ConfigManager config;
	private final Gson gson;

	@Inject
	NameOutlines(ConfigManager config, Gson gson)
	{
		this.config = config;
		this.gson = gson;
	}

	static String cleanName(String name)
	{
		String label = name == null ? "" : Text.removeTags(name).replace('\u00a0', ' ').trim();
		return "null".equalsIgnoreCase(label) ? "" : label;
	}

	// A NUL prefix cannot collide with a displayed game name. Existing named
	// rules keep their original keys and colors.
	static String family(String name, int id)
	{
		String clean = cleanName(name);
		return clean.isEmpty() && id >= 0 ? "\0" + id : clean;
	}

	static String family(NPC npc)
	{
		String clean = cleanName(npc.getName());
		if (!clean.isEmpty())
		{
			return clean;
		}
		return family("", formId(npc));
	}

	static int formId(NPC npc)
	{
		NPCComposition form = npc.getTransformedComposition();
		return form == null ? npc.getId() : form.getId();
	}

	static String label(String family)
	{
		if (isDefinition(family))
		{
			return "NPC ID " + family.substring(1);
		}
		return family.startsWith("\0") ? "Unnamed NPC #" + family.substring(1) : family;
	}

	static String definition(int id)
	{
		return "\1" + id;
	}

	static boolean isDefinition(String key)
	{
		return key.startsWith("\1");
	}

	// The label is also the identity of this exact-name rule. Encode it losslessly
	// so punctuation, dots and spaces never become part of RuneLite's key syntax.
	static String key(String name)
	{
		return PREFIX + Base64.getUrlEncoder().withoutPadding()
			.encodeToString(name.getBytes(StandardCharsets.UTF_8));
	}

	void save(Rule rule)
	{
		StoredStyles data = new StoredStyles();
		data.version = rule.includedIds == null ? 3 : 4;
		data.includedIds = rule.includedIds;
		data.visible = rule.visible;
		data.groupId = rule.groupId;
		data.npcName = rule.npcName;
		data.previewId = rule.previewId;
		data.enabled = rule.enabled;
		data.overrides = new EnumMap<>(HighlightColor.class);
		rule.overrides.forEach((channel, color) -> data.overrides.put(channel, color.getRGB()));
		config.setConfiguration(GROUP, key(rule.name), gson.toJson(data));
	}

	void remove(String name)
	{
		config.unsetConfiguration(GROUP, key(name));
	}

	void saveGroups(Map<String, TagGroup> groups)
	{
		config.setConfiguration(GROUP, GROUPS_KEY, gson.toJson(groups.values().toArray(new TagGroup[0])));
	}

	void saveTagOrder(Collection<String> keys)
	{
		config.setConfiguration(GROUP, ORDER_KEY, gson.toJson(keys));
	}

	List<String> loadTagOrder()
	{
		String value = config.getConfiguration(GROUP, ORDER_KEY);
		if (value != null)
		{
			try
			{
				String[] keys = gson.fromJson(value, String[].class);
				if (keys != null) return Arrays.asList(keys);
			}
			catch (JsonParseException malformed)
			{
				// Older profiles and damaged order data use the original name ordering.
			}
		}
		return List.of();
	}

	Map<String, TagGroup> loadGroups()
	{
		Map<String, TagGroup> groups = new LinkedHashMap<>();
		String value = config.getConfiguration(GROUP, GROUPS_KEY);
		if (value != null)
		{
			try
			{
				TagGroup[] saved = gson.fromJson(value, TagGroup[].class);
				if (saved != null)
				{
					// Preserve both groups if an old pasted name normalizes to an existing name.
					Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
					names.add(TagGroup.UNGROUPED.name);
					for (TagGroup group : saved)
					{
						if (group != null && group.name != null && TagGroup.validName(group.name)) names.add(group.name);
					}
					for (TagGroup group : saved)
					{
						if (group != null && group.id != null && !group.id.isBlank() && group.name != null && !group.name.isBlank())
						{
							if (!TagGroup.validName(group.name))
							{
								String base = group.name.replaceAll("\\p{Cc}", " ").strip();
								if (base.isEmpty()) base = "Recovered group";
								String name = base;
								for (int i = 2; !names.add(name); i++) name = base + " (" + i + ")";
								group = new TagGroup(group.id, name, group.visible);
							}
							groups.put(group.id, group);
						}
					}
				}
			}
			catch (JsonParseException malformed)
			{
				// Tags with missing groups remain accessible in Ungrouped.
			}
		}
		if (!groups.containsKey(TagGroup.UNGROUPED.id))
		{
			Map<String, TagGroup> withUngrouped = new LinkedHashMap<>();
			withUngrouped.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			withUngrouped.putAll(groups);
			return withUngrouped;
		}
		return groups;
	}

	Map<String, Rule> load()
	{
		Map<String, Rule> rules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		String prefix = GROUP + "." + PREFIX;
		for (String fullKey : config.getConfigurationKeys(prefix))
		{
			String name;
			try
			{
				byte[] decoded = Base64.getUrlDecoder().decode(fullKey.substring(prefix.length()));
				name = new String(decoded, StandardCharsets.UTF_8);
			}
			catch (IllegalArgumentException malformedKey)
			{
				continue;
			}
			if (name.isEmpty())
			{
				continue;
			}
			Rule rule = loadRule(name);
			if (rule != null)
			{
				rules.put(name, rule);
			}
		}
		return rules;
	}

	private Rule loadRule(String name)
	{
		String key = key(name);
		String value = config.getConfiguration(GROUP, key);
		if (value == null)
		{
			return null;
		}
		if (!value.trim().startsWith("{"))
		{
			// Original profiles stored RuneLite's native Color under this same key.
			Color legacy = config.getConfiguration(GROUP, key, Color.class);
			return legacy == null ? null : new Rule(name, legacy);
		}
		try
		{
			StoredStyles data = gson.fromJson(value, StoredStyles.class);
			if (data.enabled == null)
			{
				return null;
			}
			Rule rule = new Rule(name, data.enabled);
			rule.npcName = cleanName(data.npcName);
			rule.previewId = rule.byName() && data.previewId != null && data.previewId >= 0 ? data.previewId : null;
			rule.visible = data.visible;
			if (data.groupId != null)
			{
				rule.groupId = data.groupId;
			}
			if (data.version == 2 && data.colors != null)
			{
				readColor(rule, HighlightColor.OUTLINE_BORDER, data.colors.get(HighlightStyle.OUTLINE));
				Integer tile = data.colors.get(HighlightStyle.TRUE_TILE);
				if (tile != null)
				{
					Color border = new Color(tile, true);
					rule.overrides.put(HighlightColor.TILE_BORDER, border);
					// V2 derived the fill from the border at one sixth of its opacity.
					rule.overrides.put(HighlightColor.TILE_FILL, new Color(border.getRed(), border.getGreen(),
						border.getBlue(), border.getAlpha() / 6));
				}
			}
			else if ((data.version == 3 || data.version == 4) && data.overrides != null)
			{
				if (data.version == 4 && data.includedIds == null) return null;
				rule.setIncludedIds(data.includedIds);
				data.overrides.forEach((channel, argb) -> readColor(rule, channel, argb));
			}
			else
			{
				return null;
			}
			return rule;
		}
		catch (JsonParseException | IllegalArgumentException ex)
		{
			return null;
		}
	}

	private static void readColor(Rule rule, HighlightColor channel, Integer argb)
	{
		if (channel != null && argb != null)
		{
			rule.overrides.put(channel, new Color(argb, true));
		}
	}

	private static final class StoredStyles
	{
		int version;
		boolean visible;
		String groupId;
		String npcName;
		Integer previewId;
		Set<Integer> includedIds;
		Set<HighlightStyle> enabled;
		Map<HighlightStyle, Integer> colors; // V2
		Map<HighlightColor, Integer> overrides; // V3
	}

	static final class Rule
	{
		final String name;
		final IndividualTag individual;
		String npcName = "";
		Integer previewId;
		// Null follows all present and future forms. An empty set deliberately matches none.
		private Set<Integer> includedIds;
		boolean visible = true;
		String groupId = TagGroup.UNGROUPED.id;
		final EnumSet<HighlightStyle> enabled = EnumSet.allOf(HighlightStyle.class);
		final EnumMap<HighlightColor, Color> overrides = new EnumMap<>(HighlightColor.class);
		// Live picker previews never enter the saved overrides or a copy for another tag.
		private HighlightColor previewChannel;
		private Color previewColor;

		Rule(String name, Color outlineColor)
		{
			this(name, EnumSet.of(HighlightStyle.OUTLINE));
			overrides.put(HighlightColor.OUTLINE_BORDER, outlineColor);
		}

		Rule(String name, Set<HighlightStyle> styles)
		{
			this.name = name;
			individual = IndividualTag.parse(name);
			enabled.retainAll(styles);
		}

		Color color(HighlightColor channel, Map<HighlightColor, Color> defaults)
		{
			return channel == previewChannel ? previewColor : overrides.getOrDefault(channel, defaults.get(channel));
		}

		void changeColor(HighlightColor channel, Color color, boolean save)
		{
			if (!save && color != null)
			{
				previewChannel = channel;
				previewColor = color;
				return;
			}
			if (previewChannel == channel)
			{
				previewChannel = null;
				previewColor = null;
			}
			if (save && color == null)
			{
				overrides.remove(channel);
			}
			else if (save)
			{
				overrides.put(channel, color);
			}
		}

		Rule copyAs(String name)
		{
			Rule copy = new Rule(name, enabled);
			copy.npcName = npcName;
			if (copy.byName() && name.equalsIgnoreCase(this.name))
			{
				copy.previewId = previewId;
				copy.includedIds = includedIds;
			}
			copy.visible = visible;
			copy.groupId = groupId;
			copy.overrides.putAll(overrides);
			return copy;
		}

		void applyAppearance(Rule source)
		{
			if (source == this) return;
			enabled.clear();
			enabled.addAll(source.enabled);
			overrides.clear();
			overrides.putAll(source.overrides);
		}

		boolean byName()
		{
			return individual == null && !isDefinition(name) && !name.startsWith("\0");
		}

		Set<Integer> includedIds()
		{
			return includedIds;
		}

		void setIncludedIds(Set<Integer> ids)
		{
			if (ids != null && (!byName() || ids.stream().anyMatch(id -> id == null || id < 0)))
			{
				throw new IllegalArgumentException("A name tag needs valid NPC IDs.");
			}
			includedIds = ids == null ? null : Collections.unmodifiableSet(new TreeSet<>(ids));
		}

		boolean includesId(int id)
		{
			return includedIds == null || includedIds.contains(id);
		}

		String label()
		{
			if (individual != null)
			{
				String who = npcName.isEmpty() ? "NPC #" + individual.definition : npcName;
				return who + " · " + individual.anchor.getX() + ", " + individual.anchor.getY() + " (#" + individual.slot + ")";
			}
			return isDefinition(name) && !npcName.isEmpty() ? npcName + " · ID " + name.substring(1) : NameOutlines.label(name);
		}

		boolean sameSettings(Rule other)
		{
			return groupId.equals(other.groupId) && visible == other.visible && Objects.equals(includedIds, other.includedIds)
				&& enabled.equals(other.enabled) && overrides.equals(other.overrides);
		}
	}
}
