package com.anothernpcindicator;

import java.util.Map;

final class TagGroup
{
	static final TagGroup UNGROUPED = new TagGroup("ungrouped", "Ungrouped", true);
	final String id;
	final String name;
	final boolean visible;

	static String normalizeName(String input)
	{
		return input.replace('\t', ' ').strip();
	}

	static boolean validName(String name)
	{
		return !name.isEmpty() && name.chars().noneMatch(Character::isISOControl);
	}

	TagGroup(String id, String name, boolean visible)
	{
		this.id = id;
		this.name = normalizeName(name);
		this.visible = visible;
	}

	static TagGroup forRule(Map<String, TagGroup> groups, NameOutlines.Rule rule)
	{
		TagGroup group = groups.get(rule.groupId);
		return group != null ? group : groups.getOrDefault(UNGROUPED.id, UNGROUPED);
	}

	@Override
	public String toString()
	{
		return name;
	}
}
