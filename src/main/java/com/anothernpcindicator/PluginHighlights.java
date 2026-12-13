package com.anothernpcindicator;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.npchighlight.NpcIndicatorsConfig;
import net.runelite.client.util.Text;

/** Read-only adapters for the active RuneLite profile. All writes go through HighlightImport. */
final class PluginHighlights
{
	enum Source
	{
		BETTER("Better NPC Highlight", "BetterNpcHighlight"),
		INDICATORS("NPC Indicators", "npcindicators");

		final String label;
		final String group;

		Source(String label, String group)
		{
			this.label = label;
			this.group = group;
		}
	}

	private static final Color CYAN_FILL = new Color(0, 255, 255, 20);
	private static final int[] PRESETS = {0xE03C31, 0x25C54F, 0xCF8AFD, 0x26FFA9, 0x0096C8};
	private final Source source;
	private final ConfigManager config;
	private final NpcDirectory directory;
	private final Client client;
	private final HighlightShare.Bundle bundle = new HighlightShare.Bundle();
	private final Map<String, NameOutlines.Rule> bySelector = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	private final List<Runnable> steps = new ArrayList<>();
	private List<String> cachedNames;
	private boolean wildcard;

	PluginHighlights(Source source, ConfigManager config, NpcDirectory directory, Client client)
	{
		this.source = source;
		this.config = config;
		this.directory = directory;
		this.client = client;
	}

	// Snapshot RuneLite state on the client thread. Only the returned work runs on the import worker.
	Supplier<HighlightShare.Bundle> prepare()
	{
		if (source == Source.BETTER)
		{
			for (HighlightStyle style : HighlightStyle.values())
			{
				readBetterStyle(style);
			}
		}
		else readIndicators();
		return this::expand;
	}

	private HighlightShare.Bundle expand()
	{
		steps.forEach(Runnable::run);
		if (source == Source.BETTER)
		{
			// Better resolves each style independently: an ID wins over its name for that style.
			for (NameOutlines.Rule rule : bundle.rules.values())
			{
				NameOutlines.Rule family = bySelector.get(rule.npcName);
				if (family != null && NameOutlines.isDefinition(rule.name))
				{
					for (HighlightStyle style : HighlightStyle.values())
					{
						if (!rule.overrides.containsKey(style.channels.get(0)) && family.overrides.containsKey(style.channels.get(0)))
						{
							style.channels.forEach(ch -> rule.overrides.put(ch, family.overrides.get(ch)));
							if (family.enabled.contains(style))
							{
								rule.enabled.add(style);
							}
						}
					}
				}
			}
			bundle.notes.add("Imports scene highlight colors and styles. Animated colors use their configured base color. Labels, timers and Slayer-task highlights are outside this import.");
		}
		else
		{
			bundle.notes.add("Imports saved Tag-All names and their styles. Individual Tag selections live only in NPC Indicators’ memory.");
		}
		if (wildcard)
		{
			bundle.notes.add("Wildcard patterns were expanded to matching names in the current game cache.");
		}
		if (!bundle.rules.isEmpty())
		{
			bundle.groups.put(source.label, new TagGroup(source.label, source.label, true));
		}
		else
		{
			bundle.notes.add("No saved scene highlights found in this RuneLite profile.");
		}
		return bundle;
	}

	private NameOutlines.Rule rule(String key)
	{
		return bySelector.computeIfAbsent(key, ignored ->
		{
			NameOutlines.Rule result = new NameOutlines.Rule(key, EnumSet.noneOf(HighlightStyle.class));
			result.groupId = source.label;
			bundle.rules.put(key, result);
			return result;
		});
	}

	private void queueNames(String input, Consumer<NameOutlines.Rule> apply)
	{
		if (input.contains("*") && cachedNames == null) cachedNames = List.copyOf(directory.names());
		steps.add(() -> names(input).forEach(name -> apply.accept(rule(name))));
	}

	private List<String> names(String input)
	{
		String name = NameOutlines.cleanName(input);
		if (name.isEmpty())
		{
			return List.of();
		}
		if (!name.contains("*"))
		{
			return List.of(name);
		}
		wildcard = true;
		// RuneLite treats only '*' as a wildcard. Compile once for the whole cache.
		Pattern pattern = Pattern.compile(Arrays.stream(name.split("\\*+", -1)).map(Pattern::quote)
			.collect(Collectors.joining(".*")), Pattern.CASE_INSENSITIVE);
		List<String> matches = cachedNames.stream().filter(n -> !n.startsWith("\0") && pattern.matcher(n).matches())
			.collect(Collectors.toList());
		if (matches.isEmpty())
		{
			bundle.notes.add("No cached NPC names matched " + name + ".");
		}
		return matches;
	}

	private void readBetterStyle(HighlightStyle style)
	{
		String key = betterKey(style);
		boolean enabled = flag(key + "Highlight", true);
		boolean global = flag(key + "UseGlobalColor", style == HighlightStyle.TILE || style == HighlightStyle.TRUE_TILE || style == HighlightStyle.SW_TILE);
		Color border = color(global ? "globalTileColor" : key + "Color", style == HighlightStyle.AREA && !global ? new Color(0, 255, 255, 50) : Color.CYAN);
		Color fill = color(global ? "globalFillColor" : key + "FillColor", CYAN_FILL);
		for (boolean ids : new boolean[]{true, false})
		{
			String raw = config.getConfiguration(source.group, key + (ids ? "Ids" : "Names"));
			for (String entry : betterEntries(raw))
			{
				String[] parts = entry.split(":", 2);
				String suffix = parts.length == 2 ? parts[1] : "";
				Color edge = border;
				Color inside = style == HighlightStyle.AREA ? border : fill;
				if (suffix.matches("[1-5]"))
				{
					int rgb = PRESETS[Integer.parseInt(suffix) - 1];
					edge = color("presetColor" + suffix, new Color(rgb));
					inside = color("presetFillColor" + suffix, new Color((20 << 24) | rgb, true));
				}
				else if (suffix.matches("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))
				{
					int argb = (int) Long.parseLong(suffix.substring(1), 16);
					edge = new Color(argb);
					int alpha = suffix.length() == 9 ? argb >>> 24 : style == HighlightStyle.AREA ? 20 : fill.getAlpha();
					inside = new Color((alpha << 24) | (argb & 0xffffff), true);
				}
				Color finalEdge = edge, finalFill = inside;
				Consumer<NameOutlines.Rule> apply = rule ->
				{
					if (!rule.overrides.containsKey(style.channels.get(0)))
					{
						setStyle(rule, style, enabled, finalEdge, finalFill);
					}
				};
				if (!ids)
				{
					queueNames(parts[0], apply);
					continue;
				}
				Integer id = parseId(parts[0]);
				if (id == null)
				{
					bundle.notes.add("Skipped invalid " + style.label + " ID " + parts[0] + ".");
					continue;
				}
				String name = directory.displayName(client, id);
				steps.add(() ->
				{
					NameOutlines.Rule target = rule(NameOutlines.definition(id));
					target.npcName = name;
					apply.accept(target);
				});
			}
		}
	}

	private void readIndicators()
	{
		NpcIndicatorsConfig settings = config.getConfig(NpcIndicatorsConfig.class);
		EnumSet<HighlightStyle> styles = EnumSet.noneOf(HighlightStyle.class);
		if (settings.highlightHull()) styles.add(HighlightStyle.HULL);
		if (settings.highlightTile()) styles.add(HighlightStyle.TILE);
		if (settings.highlightTrueTile()) styles.add(HighlightStyle.TRUE_TILE);
		if (settings.highlightSouthWestTile()) styles.add(HighlightStyle.SW_TILE);
		if (settings.highlightSouthWestTrueTile()) styles.add(HighlightStyle.SW_TRUE_TILE);
		if (settings.highlightOutline()) styles.add(HighlightStyle.OUTLINE);
		Color border = settings.highlightColor();
		Color fill = settings.fillColor();
		for (String entry : Text.fromCSV(settings.getNpcToHighlight()))
		{
			queueNames(entry, rule -> styles.forEach(style -> setStyle(rule, style, true, border, fill)));
		}
		Set<Integer> ids = new LinkedHashSet<>();
		for (String key : List.of("tagstyle_", "highlightcolor_"))
		{
			String prefix = source.group + "." + key;
			for (String fullKey : config.getConfigurationKeys(prefix))
			{
				Integer id = parseId(fullKey.substring(prefix.length()));
				if (id != null)
				{
					ids.add(id);
				}
			}
		}
		for (int id : ids)
		{
			String name = directory.displayName(client, id);
			Color edge = color("highlightcolor_" + id, border);
			String selected = config.getConfiguration(source.group, "tagstyle_" + id);
			steps.add(() ->
			{
				if (!bySelector.containsKey(name)) return; // A preference alone does not tag an NPC.
				NameOutlines.Rule rule = rule(NameOutlines.definition(id));
				rule.npcName = name;
				for (HighlightStyle style : HighlightStyle.values())
				{
					if (selected == null ? styles.contains(style) : betterKey(style).toLowerCase(Locale.ROOT).equals(selected))
					{
						setStyle(rule, style, true, edge, fill);
					}
				}
			});
		}
	}

	private static void setStyle(NameOutlines.Rule rule, HighlightStyle style, boolean enabled, Color border, Color fill)
	{
		if (enabled)
		{
			rule.enabled.add(style);
		}
		for (HighlightColor channel : style.channels)
		{
			rule.overrides.put(channel, channel.name().endsWith("_FILL") ? fill : border);
		}
	}

	private static String betterKey(HighlightStyle style)
	{
		switch (style)
		{
			case SW_TILE: return "swTile";
			case SW_TRUE_TILE: return "swTrueTile";
			case TRUE_TILE: return "trueTile";
			default: return style.name().toLowerCase(Locale.ROOT);
		}
	}

	private boolean flag(String key, boolean fallback)
	{
		String value = config.getConfiguration(source.group, key);
		return value == null ? fallback : Boolean.parseBoolean(value);
	}

	private Color color(String key, Color fallback)
	{
		Color value = config.getConfiguration(source.group, key, Color.class);
		return value == null ? fallback : value;
	}

	private static Integer parseId(String text)
	{
		try
		{
			int id = Integer.parseInt(text);
			return id >= 0 ? id : null;
		}
		catch (NumberFormatException invalid)
		{
			return null;
		}
	}

	private static void addEntry(List<String> entries, StringBuilder entry)
	{
		String value = entry.toString().strip();
		if (!value.isEmpty())
		{
			entries.add(value);
		}
	}

	private static List<String> betterEntries(String text)
	{
		List<String> entries = new ArrayList<>();
		if (text == null)
		{
			return entries;
		}
		StringBuilder entry = new StringBuilder();
		for (int i = 0; i < text.length(); i++)
		{
			char c = text.charAt(i);
			if (c == '\\' && i + 1 < text.length())
			{
				entry.append(text.charAt(++i));
			}
			else if (c == ',')
			{
				addEntry(entries, entry);
				entry.setLength(0);
			}
			else
			{
				entry.append(c);
			}
		}
		addEntry(entries, entry);
		return entries;
	}
}
