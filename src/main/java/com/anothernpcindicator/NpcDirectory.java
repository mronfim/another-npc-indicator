package com.anothernpcindicator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.NPCComposition;

/** An index of named NPC definitions, built on demand on the client thread. */
final class NpcDirectory
{
	// RuneLite cache ConfigType.NPC. The cache library is separate from the client API.
	static final int NPC_CONFIG_GROUP = 9;
	static final int BATCH_SIZE = 128;
	private final int[] ids;
	private final Map<String, Result> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	private final Map<Integer, List<Integer>> parentsByForm = new HashMap<>();
	private final Set<Integer> transformingIds = new HashSet<>();
	private int cursor;

	static NpcDirectory open(Client client)
	{
		IndexDataBase config = client.getIndexConfig();
		int[] ids = config == null ? null : config.getFileIds(NPC_CONFIG_GROUP);
		return ids == null || ids.length == 0 ? null : new NpcDirectory(ids);
	}

	private NpcDirectory(int[] ids)
	{
		this.ids = ids.clone();
		Arrays.sort(this.ids);
	}

	boolean isBuilt()
	{
		return cursor == ids.length;
	}

	boolean buildNextBatch(Client client)
	{
		int end = Math.min(ids.length, cursor + BATCH_SIZE);
		while (cursor < end)
		{
			int id = ids[cursor++];
			NPCComposition definition = client.getNpcDefinition(id);
			if (definition == null)
			{
				continue;
			}
			String name = NameOutlines.family(definition.getName(), id);
			byName.computeIfAbsent(name, label -> new Result(label, new ArrayList<>())).ids.add(id);
			int[] forms = definition.getConfigs();
			if (forms != null)
			{
				transformingIds.add(id);
				for (int form : forms)
				{
					if (form >= 0)
					{
						parentsByForm.computeIfAbsent(form, unused -> new ArrayList<>()).add(id);
					}
				}
			}
		}
		return isBuilt();
	}

	Result lookup(Client client, String input)
	{
		String query = input.trim();
		if (query.isEmpty())
		{
			return null;
		}
		if (query.matches("[0-9]+"))
		{
			int requestedId;
			try
			{
				requestedId = Integer.parseInt(query);
			}
			catch (NumberFormatException outsideIdRange)
			{
				return null;
			}
			if (Arrays.binarySearch(ids, requestedId) < 0)
			{
				return null;
			}
			return new Result(NameOutlines.definition(requestedId), List.of(requestedId));
		}
		Result family = byName.get(query);
		if (family == null)
		{
			return null;
		}
		Set<Integer> resultIds = new TreeSet<>(family.ids);
		for (int id : family.ids)
		{
			resultIds.addAll(parentsByForm.getOrDefault(id, List.of()));
		}
		// A quest NPC's visible form can change after the index was built.
		resultIds.removeIf(id -> transformingIds.contains(id) && !family.name.equalsIgnoreCase(currentName(client, id)));
		return resultIds.isEmpty() ? null : new Result(family.name, List.copyOf(resultIds));
	}

	Set<String> names()
	{
		return byName.keySet();
	}

	String displayName(Client client, int id)
	{
		if (Arrays.binarySearch(ids, id) < 0)
		{
			return "";
		}
		String name = currentName(client, id);
		return name.startsWith("\0") ? "" : name;
	}

	private String currentName(Client client, int id)
	{
		NPCComposition definition = client.getNpcDefinition(id);
		if (definition != null && definition.getConfigs() != null)
		{
			NPCComposition form = definition.transform();
			if (form != null)
			{
				definition = form;
			}
		}
		return definition == null ? "" : NameOutlines.family(definition.getName(), definition.getId());
	}

	static final class Result
	{
		final String name;
		final List<Integer> ids;

		Result(String name, List<Integer> ids)
		{
			this.name = name;
			this.ids = ids;
		}
	}
}
