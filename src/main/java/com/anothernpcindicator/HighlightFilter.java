package com.anothernpcindicator;

import com.google.common.primitives.Ints;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Matches saved selectors. Actor slots, coordinates and preview IDs are not NPC selectors. */
final class HighlightFilter
{
	final String text;
	final Integer id;

	HighlightFilter(String input)
	{
		text = input.strip().toLowerCase(Locale.ROOT);
		id = parseId(text);
	}

	static Integer parseId(String value)
	{
		return !value.isEmpty() && Character.isDigit(value.charAt(0)) ? Ints.tryParse(value) : null;
	}

	boolean containsText(String name)
	{
		return name.toLowerCase(Locale.ROOT).contains(text);
	}

	boolean matches(HighlightsPanel.Row row, Map<Integer, Set<String>> definitionNames)
	{
		NameOutlines.Rule rule = row.rule;
		if (id != null)
		{
			if (!rule.byName()) return id.equals(row.definitionId);
			if (rule.includedIds() != null) return rule.includesId(id);
			return definitionNames.getOrDefault(id, Set.of()).stream().anyMatch(rule.name::equalsIgnoreCase);
		}
		if (containsText(rule.label())) return true;
		return row.definitionId != null && definitionNames.getOrDefault(row.definitionId, Set.of()).stream()
			.anyMatch(this::containsText);
	}
}
