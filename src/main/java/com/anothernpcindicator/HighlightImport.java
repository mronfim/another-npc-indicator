package com.anothernpcindicator;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Prepared against one profile revision. Building the preview performs no writes. */
final class HighlightImport
{
	static final int BATCH_SIZE = 32;
	enum Status { NEW, IDENTICAL, CONFLICT }

	static final class Entry
	{
		final NameOutlines.Rule incoming;
		final NameOutlines.Rule existing;
		final Status status;

		Entry(NameOutlines.Rule incoming, NameOutlines.Rule existing, Map<HighlightColor, Color> defaults)
		{
			this.incoming = incoming;
			this.existing = existing;
			if (existing == null)
			{
				status = Status.NEW;
			}
			else
			{
				// An export of our own inherited colors should round-trip as an identical entry.
				NameOutlines.Rule resolved = existing.copyAs(existing.name);
				for (HighlightStyle style : existing.enabled)
				{
					for (HighlightColor channel : style.channels)
					{
						resolved.overrides.computeIfAbsent(channel, defaults::get);
					}
				}
				status = incoming.sameSettings(resolved) ? Status.IDENTICAL : Status.CONFLICT;
			}
		}
	}

	final List<String> notes;
	final List<Entry> entries = new ArrayList<>();
	final List<TagGroup> newGroups = new ArrayList<>();
	final List<TagGroup> emptyGroups = new ArrayList<>();
	final List<String> retainedVisibility = new ArrayList<>();
	final Map<String, TagGroup> groups;
	final Map<HighlightColor, Color> defaults;

	HighlightImport(HighlightShare.Bundle bundle, Map<String, NameOutlines.Rule> localRules,
		Map<String, TagGroup> localGroups, Map<HighlightColor, Color> defaults)
	{
		this.defaults = defaults;
		notes = List.copyOf(bundle.notes);
		groups = new LinkedHashMap<>(localGroups);
		Map<String, TagGroup> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		localGroups.values().forEach(g -> byName.put(g.name, g));
		// On a fresh profile, Ungrouped should occupy the sender's slot as well.
		boolean fresh = localRules.isEmpty() && localGroups.keySet().equals(Set.of(TagGroup.UNGROUPED.id));
		if (fresh && bundle.groups.values().stream().anyMatch(g -> TagGroup.UNGROUPED.name.equalsIgnoreCase(g.name)))
		{
			groups.clear();
		}
		for (TagGroup shared : bundle.groups.values())
		{
			TagGroup group = byName.get(shared.name);
			if (group == null)
			{
				group = new TagGroup(UUID.randomUUID().toString(), shared.name, shared.visible);
				newGroups.add(group);
				byName.put(group.name, group);
			}
			else if (group.visible != shared.visible)
			{
				retainedVisibility.add(group.name);
			}
			groups.put(group.id, group);
		}

		Set<String> populated = new HashSet<>();
		for (NameOutlines.Rule shared : HighlightShare.inGroupOrder(bundle.rules.values(), bundle.groups))
		{
			NameOutlines.Rule local = localRules.get(shared.name);
			// Keep the local spelling so replacement updates the same persisted key.
			NameOutlines.Rule incoming = shared.copyAs(local == null ? shared.name : local.name);
			incoming.groupId = byName.get(shared.groupId).id;
			populated.add(incoming.groupId);
			if (local != null)
			{
				incoming.previewId = local.previewId;
				local = local.copyAs(local.name);
				local.groupId = TagGroup.forRule(localGroups, local).id;
			}
			entries.add(new Entry(incoming, local, defaults));
		}
		for (TagGroup group : newGroups)
		{
			if (!populated.contains(group.id)) emptyGroups.add(group);
		}
	}

	Selection select(Set<String> checked, boolean includeEmpty)
	{
		List<Entry> selected = new ArrayList<>();
		Set<String> needed = new HashSet<>();
		if (includeEmpty) emptyGroups.forEach(group -> needed.add(group.id));
		int replacements = 0;
		for (Entry entry : entries)
		{
			if (entry.status == Status.IDENTICAL || !checked.contains(entry.incoming.name)) continue;
			selected.add(entry);
			needed.add(entry.incoming.groupId);
			if (entry.status == Status.CONFLICT) replacements++;
		}
		Map<String, TagGroup> merged = new LinkedHashMap<>(groups);
		int added = 0;
		for (TagGroup group : newGroups)
		{
			if (needed.contains(group.id)) added++;
			else merged.remove(group.id);
		}
		return new Selection(selected, merged, added, replacements);
	}

	/** Snapshot of the confirmed rows in share order, independent of the order of clicks. */
	static final class Selection
	{
		final List<Entry> entries;
		final Map<String, TagGroup> groups;
		final int addedGroups;
		final int replacements;

		private Selection(List<Entry> entries, Map<String, TagGroup> groups, int addedGroups, int replacements)
		{
			this.entries = List.copyOf(entries);
			this.groups = groups;
			this.addedGroups = addedGroups;
			this.replacements = replacements;
		}

		boolean isEmpty()
		{
			return entries.isEmpty() && addedGroups == 0;
		}

		// Each call runs on a separate client tick. Only the first and last write shared metadata.
		int applyBatch(NameOutlines storage, Set<String> tagOrder, int start)
		{
			if (start == 0 && addedGroups > 0) storage.saveGroups(groups);
			int end = Math.min(start + BATCH_SIZE, entries.size());
			for (int i = start; i < end; i++)
			{
				Entry entry = entries.get(i);
				storage.save(entry.incoming);
				// In-place replacements retain their slot. Moved tags join the end of their new group.
				if (entry.existing == null || !entry.incoming.groupId.equals(entry.existing.groupId))
				{
					tagOrder.remove(entry.incoming.name);
					tagOrder.add(entry.incoming.name);
				}
			}
			if (end == entries.size() && !entries.isEmpty()) storage.saveTagOrder(List.copyOf(tagOrder));
			return end;
		}
	}
}
