package com.anothernpcindicator;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.awt.Color;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.inject.Inject;
import net.runelite.api.coords.WorldPoint;

/** Portable format. Group names and NPC selectors travel between profiles, local IDs do not. */
final class HighlightShare
{
	private static final String FORMAT = "another-npc-indicator";
	private static final Pattern ARGB = Pattern.compile("#[0-9a-fA-F]{8}");
	private final Gson gson;

	@Inject
	HighlightShare(Gson gson)
	{
		this.gson = gson;
	}

	String encode(Collection<NameOutlines.Rule> rules, Map<String, TagGroup> groups, Map<HighlightColor, Color> defaults)
	{
		JsonObject root = new JsonObject();
		root.addProperty("format", FORMAT);
		root.addProperty("version", rules.stream().anyMatch(rule -> rule.includedIds() != null) ? 4 : 3);
		JsonArray folders = new JsonArray();
		for (TagGroup group : groups.values())
		{
			JsonObject folder = new JsonObject();
			folder.addProperty("name", group.name);
			folder.addProperty("visible", group.visible);
			folders.add(folder);
		}
		root.add("groups", folders);
		JsonArray tags = new JsonArray();
		for (NameOutlines.Rule rule : inGroupOrder(rules, groups))
		{
			JsonObject tag = new JsonObject();
			if (rule.individual != null)
			{
				IndividualTag target = rule.individual;
				JsonObject spawn = new JsonObject();
				spawn.addProperty("definitionId", target.definition);
				spawn.addProperty("slot", target.slot);
				spawn.addProperty("instance", target.instance);
				spawn.addProperty("x", target.anchor.getX());
				spawn.addProperty("y", target.anchor.getY());
				spawn.addProperty("plane", target.anchor.getPlane());
				tag.add("spawn", spawn);
			}
			else if (NameOutlines.isDefinition(rule.name))
			{
				tag.addProperty("definitionId", Integer.parseInt(rule.name.substring(1)));
			}
			else if (rule.name.startsWith("\0"))
			{
				tag.addProperty("id", Integer.parseInt(rule.name.substring(1)));
			}
			else
			{
				tag.addProperty("name", rule.name);
			}
			if ((rule.individual != null || NameOutlines.isDefinition(rule.name)) && !rule.npcName.isEmpty())
			{
				tag.addProperty("displayName", rule.npcName);
			}
			tag.addProperty("group", TagGroup.forRule(groups, rule).name);
			if (rule.includedIds() != null)
			{
				JsonArray ids = new JsonArray();
				rule.includedIds().forEach(ids::add);
				tag.add("includedIds", ids);
			}
			tag.addProperty("visible", rule.visible);
			JsonArray styles = new JsonArray();
			rule.enabled.forEach(style -> styles.add(style.name()));
			tag.add("styles", styles);
			// Keep saved swatches on disabled layers too. Only shared, enabled layers need inherited colors.
			Map<HighlightColor, Color> colors = new EnumMap<>(rule.overrides);
			for (HighlightStyle style : rule.enabled)
			{
				for (HighlightColor channel : style.channels)
				{
					colors.computeIfAbsent(channel, defaults::get);
				}
			}
			tag.add("colors", encodeColors(colors));
			tags.add(tag);
		}
		root.add("tags", tags);
		return gson.toJson(root);
	}

	// The saved tag order can interleave groups, including in older clipboard exports.
	static List<NameOutlines.Rule> inGroupOrder(Collection<NameOutlines.Rule> rules, Map<String, TagGroup> groups)
	{
		Map<String, List<NameOutlines.Rule>> members = new LinkedHashMap<>();
		for (TagGroup group : groups.values()) members.put(group.id, new ArrayList<>());
		for (NameOutlines.Rule rule : rules)
		{
			String id = TagGroup.forRule(groups, rule).id;
			members.computeIfAbsent(id, ignored -> new ArrayList<>()).add(rule);
		}
		List<NameOutlines.Rule> ordered = new ArrayList<>(rules.size());
		members.values().forEach(ordered::addAll);
		return ordered;
	}

	private static JsonObject encodeColors(Map<HighlightColor, Color> colors)
	{
		JsonObject encoded = new JsonObject();
		colors.forEach((channel, color) -> encoded.addProperty(channel.name(), hex(color)));
		return encoded;
	}

	static String hex(Color color)
	{
		return String.format("#%08X", color.getRGB());
	}

	static final class Bundle
	{
		// Array order is the sender's sidebar order. Lookups for collisions are separate.
		final Map<String, TagGroup> groups = new LinkedHashMap<>();
		final Map<String, NameOutlines.Rule> rules = new LinkedHashMap<>();
		final List<String> notes = new ArrayList<>();
	}

	Bundle decode(String text)
	{
		JsonObject root;
		try (JsonReader reader = new JsonReader(new StringReader(text)))
		{
			root = object(readValue(reader, 0), "highlight export");
			require(reader.peek() == JsonToken.END_DOCUMENT, "Unexpected content after the export.");
		}
		catch (IOException ex)
		{
			throw new IllegalArgumentException("Paste a valid Another NPC Indicator JSON export.");
		}
		require(FORMAT.equals(string(root.get("format"), "format")), "Unrecognized export format.");
		int version = integer(root.get("version"), "version");
		require(version >= 1 && version <= 4, "Unsupported export version.");
		Bundle bundle = new Bundle();
		Map<String, TagGroup> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		Map<String, NameOutlines.Rule> bySelector = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		Map<HighlightColor, Color> legacyDefaults = version < 3 ? colors(root.get("defaults")) : Map.of();
		for (JsonElement item : array(root, "groups"))
		{
			JsonObject folder = object(item, "group");
			String name = groupName(folder.get("name"));
			TagGroup incoming = new TagGroup(name, name, visible(folder));
			TagGroup previous = byName.putIfAbsent(name, incoming);
			require(previous == null || previous.visible == incoming.visible, "Conflicting group entries in export: " + name);
			if (previous == null) bundle.groups.put(name, incoming);
		}
		for (JsonElement item : array(root, "tags"))
		{
			JsonObject tag = object(item, "NPC tag");
			boolean definition = tag.has("definitionId");
			boolean spawn = tag.has("spawn");
			int selectors = (definition ? 1 : 0) + (spawn ? 1 : 0) + (tag.has("id") ? 1 : 0) + (tag.has("name") ? 1 : 0);
			require(selectors == 1 && (version >= 2 || (!definition && !spawn)), "Each tag needs one NPC selector.");
			String family;
			if (spawn)
			{
				JsonObject location = object(tag.get("spawn"), "spawn");
				WorldPoint anchor = new WorldPoint(integer(location.get("x"), "x"), integer(location.get("y"), "y"),
					integer(location.get("plane"), "plane"));
				family = new IndividualTag(integer(location.get("definitionId"), "definition ID"),
					integer(location.get("slot"), "actor slot"), flag(location, "instance"), anchor).key();
			}
			else if (tag.has("name"))
			{
				family = NameOutlines.cleanName(label(tag.get("name"), "NPC name"));
				require(!family.isEmpty(), "Empty NPC name.");
			}
			else
			{
				int id = integer(tag.get(definition ? "definitionId" : "id"), "NPC ID");
				require(id >= 0, "NPC IDs must be nonnegative.");
				family = definition ? NameOutlines.definition(id) : NameOutlines.family("", id);
			}
			NameOutlines.Rule rule = new NameOutlines.Rule(family, EnumSet.noneOf(HighlightStyle.class));
			if (tag.has("includedIds"))
			{
				require(version >= 4 && rule.byName(), "ID selection requires a version 4 name tag.");
				Set<Integer> ids = new TreeSet<>();
				for (JsonElement id : array(tag, "includedIds"))
				{
					ids.add(integer(id, "NPC ID"));
				}
				rule.setIncludedIds(ids);
			}
			if ((definition || spawn) && tag.has("displayName"))
			{
				rule.npcName = NameOutlines.cleanName(label(tag.get("displayName"), "display name"));
			}
			TagGroup folder = byName.get(groupName(tag.get("group")));
			require(folder != null, "Unknown group for " + NameOutlines.label(family));
			rule.groupId = folder.id;
			rule.visible = visible(tag);
			rule.overrides.putAll(colors(tag.get(version < 3 ? "overrides" : "colors")));
			for (JsonElement styleName : array(tag, "styles"))
			{
				HighlightStyle style = named(HighlightStyle.class, string(styleName, "style"));
				rule.enabled.add(style);
				for (HighlightColor channel : style.channels)
				{
					require(rule.overrides.computeIfAbsent(channel, legacyDefaults::get) != null, "Missing color for " + style.label);
				}
			}
			NameOutlines.Rule previous = bySelector.putIfAbsent(family, rule);
			require(previous == null || rule.sameSettings(previous), "Two different entries target " + NameOutlines.label(family) + " in this export.");
			if (previous == null) bundle.rules.put(family, rule);
		}
		return bundle;
	}

	private static Map<HighlightColor, Color> colors(JsonElement value)
	{
		Map<HighlightColor, Color> result = new EnumMap<>(HighlightColor.class);
		for (Map.Entry<String, JsonElement> entry : object(value, "colors").entrySet())
		{
			HighlightColor channel = named(HighlightColor.class, entry.getKey());
			String hex = string(entry.getValue(), "color");
			require(ARGB.matcher(hex).matches(), "Expected a color in #AARRGGBB format.");
			result.put(channel, new Color((int) Long.parseLong(hex.substring(1), 16), true));
		}
		return result;
	}

	// Reject ambiguous duplicate fields and excessive nesting before materializing shared data.
	private static JsonElement readValue(JsonReader reader, int depth) throws IOException
	{
		require(depth <= 5, "Unexpected nesting in highlight export.");
		switch (reader.peek())
		{
			case BEGIN_OBJECT:
				JsonObject obj = new JsonObject();
				reader.beginObject();
				while (reader.hasNext())
				{
					String key = reader.nextName();
					require(!obj.has(key), "Repeated field in export: " + key);
					obj.add(key, readValue(reader, depth + 1));
				}
				reader.endObject();
				return obj;
			case BEGIN_ARRAY:
				JsonArray items = new JsonArray();
				reader.beginArray();
				while (reader.hasNext())
				{
					items.add(readValue(reader, depth + 1));
				}
				reader.endArray();
				return items;
			case STRING: return new JsonPrimitive(reader.nextString());
			case NUMBER: return new JsonPrimitive(new BigDecimal(reader.nextString()));
			case BOOLEAN: return new JsonPrimitive(reader.nextBoolean());
			default: throw new IllegalArgumentException("Unexpected value in highlight export.");
		}
	}

	private static <T extends Enum<T>> T named(Class<T> type, String name)
	{
		try
		{
			return Enum.valueOf(type, name);
		}
		catch (IllegalArgumentException ex)
		{
			throw new IllegalArgumentException("Unknown highlight style or color: " + name);
		}
	}

	private static String groupName(JsonElement value)
	{
		String name = TagGroup.normalizeName(string(value, "group name"));
		require(TagGroup.validName(name), "Invalid group name.");
		return name;
	}

	private static String label(JsonElement value, String field)
	{
		String label = string(value, field).strip();
		require(!label.isEmpty() && label.chars().noneMatch(Character::isISOControl), "Invalid " + field + ".");
		return label;
	}

	private static int integer(JsonElement value, String field)
	{
		require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), "Expected numeric " + field + ".");
		try
		{
			return value.getAsBigDecimal().intValueExact();
		}
		catch (ArithmeticException ex)
		{
			throw new IllegalArgumentException("Invalid " + field + ".");
		}
	}

	private static boolean visible(JsonObject item)
	{
		return flag(item, "visible");
	}

	private static boolean flag(JsonObject item, String field)
	{
		JsonElement value = item.get(field);
		require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean(), "Expected a boolean for " + field + ".");
		return value.getAsBoolean();
	}

	private static String string(JsonElement value, String field)
	{
		require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), "Expected text for " + field + ".");
		return value.getAsString();
	}

	private static JsonArray array(JsonObject parent, String key)
	{
		JsonElement value = parent.get(key);
		require(value != null && value.isJsonArray(), "Missing list of " + key + ".");
		return value.getAsJsonArray();
	}

	private static JsonObject object(JsonElement value, String field)
	{
		require(value != null && value.isJsonObject(), "Expected a " + field + " object.");
		return value.getAsJsonObject();
	}

	private static void require(boolean valid, String message)
	{
		if (!valid)
		{
			throw new IllegalArgumentException(message);
		}
	}
}
