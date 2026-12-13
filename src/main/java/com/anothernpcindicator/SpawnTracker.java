package com.anothernpcindicator;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.runelite.api.NPC;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;

/** Client-thread state. Only definitions with individual tags need candidate tracking. */
final class SpawnTracker
{
	private static final class Candidates
	{
		final Set<NameOutlines.Rule> waiting = new HashSet<>();
		final Set<NPC> actors = Collections.newSetFromMap(new IdentityHashMap<>());
		boolean changed;
	}

	private final Map<Integer, Candidates> definitions = new HashMap<>();
	private final Map<NPC, Candidates> watched = new IdentityHashMap<>();
	private final Map<NPC, NameOutlines.Rule> bound = new IdentityHashMap<>();
	// A witnessed despawn leaves a known slot in this scene. Its neighbor is not a respawn.
	private final Map<String, Integer> respawnSlots = new HashMap<>();
	private final Set<Candidates> pending = new HashSet<>();

	String key(NPC npc)
	{
		NameOutlines.Rule rule = bound.get(npc);
		return rule == null ? null : rule.name;
	}

	void clear()
	{
		respawnSlots.clear();
		clearActors();
	}

	void forgetRespawnSlots()
	{
		respawnSlots.clear();
	}

	private void clearActors()
	{
		definitions.clear();
		watched.clear();
		bound.clear();
		pending.clear();
	}

	void seed(Map<String, NameOutlines.Rule> rules, Iterable<NPC> actors)
	{
		Map<NPC, NameOutlines.Rule> previous = new IdentityHashMap<>(bound);
		clearActors();
		respawnSlots.keySet().retainAll(rules.keySet());
		for (NameOutlines.Rule rule : rules.values())
		{
			if (rule.individual != null) group(rule).waiting.add(rule);
		}
		if (definitions.isEmpty()) return;
		for (NPC actor : actors)
		{
			NameOutlines.Rule old = previous.get(actor);
			NameOutlines.Rule saved = old == null ? null : rules.get(old.name);
			if (saved != null) bind(actor, saved);
			else watch(actor);
		}
	}

	private Candidates group(NameOutlines.Rule rule)
	{
		return definitions.computeIfAbsent(rule.individual.definition, ignored -> new Candidates());
	}

	void bind(NPC npc, NameOutlines.Rule rule)
	{
		unwatch(npc);
		group(rule).waiting.remove(rule);
		respawnSlots.remove(rule.name);
		bound.put(npc, rule);
	}

	// Wait until the end of the update so that all actors and their final definitions are available.
	void watch(NPC npc)
	{
		if (definitions.isEmpty() || bound.containsKey(npc)) return;
		unwatch(npc);
		Candidates group = definitions.get(IndividualTag.baseId(npc));
		if (group != null)
		{
			group.actors.add(npc);
			watched.put(npc, group);
			changed(group);
		}
	}

	private void unwatch(NPC npc)
	{
		Candidates previous = watched.remove(npc);
		if (previous != null)
		{
			previous.actors.remove(npc);
			changed(previous);
		}
	}

	void despawn(NPC npc)
	{
		unwatch(npc);
		NameOutlines.Rule rule = bound.remove(npc);
		if (rule != null)
		{
			respawnSlots.put(rule.name, npc.getIndex());
			Candidates group = group(rule);
			group.waiting.add(rule);
			changed(group);
		}
	}

	void unload(WorldView view)
	{
		// A world-view change is followed by a fresh seed on the next tick.
		bound.keySet().removeIf(npc -> npc.getWorldView() == view);
		watched.entrySet().removeIf(entry ->
		{
			if (entry.getKey().getWorldView() != view) return false;
			entry.getValue().actors.remove(entry.getKey());
			return true;
		});
	}

	private void changed(Candidates group)
	{
		group.changed = true;
		pending.add(group);
	}

	void resolve(int tick, Consumer<NPC> matched)
	{
		if (pending.isEmpty()) return;
		for (Iterator<Candidates> it = pending.iterator(); it.hasNext();)
		{
			Candidates group = it.next();
			if (group.waiting.isEmpty() || group.actors.isEmpty())
			{
				it.remove();
				continue;
			}
			// A loaded actor can walk into range without another spawn event.
			if (!group.changed && tick % 5 != 0) continue;
			group.changed = false;
			resolve(group, matched);
			if (group.waiting.isEmpty() || group.actors.isEmpty()) it.remove();
		}
	}

	private void resolve(Candidates group, Consumer<NPC> matched)
	{
		Map<NPC, WorldPoint> locations = new IdentityHashMap<>();
		for (NPC npc : group.actors)
		{
			if (npc.getWorldView() != null)
			{
				WorldPoint tile = IndividualTag.location(npc);
				if (tile != null) locations.put(npc, tile);
			}
		}

		// Competing tags must be resolved together. A unique slot match wins over nearby claims.
		Map<NPC, NameOutlines.Rule> claims = new IdentityHashMap<>();
		Set<NPC> ambiguous = Collections.newSetFromMap(new IdentityHashMap<>());
		for (NameOutlines.Rule rule : group.waiting)
		{
			Integer respawnSlot = respawnSlots.get(rule.name);
			NPC actor = candidate(rule.individual, respawnSlot, locations);
			if (actor == null) continue;
			NameOutlines.Rule other = claims.get(actor);
			int priority = claimPriority(rule, actor);
			if (other == null || priority > claimPriority(other, actor))
			{
				claims.put(actor, rule);
				ambiguous.remove(actor);
			}
			else if (priority == claimPriority(other, actor))
			{
				ambiguous.add(actor);
			}
		}
		claims.forEach((actor, rule) ->
		{
			if (ambiguous.contains(actor)) return;
			group.waiting.remove(rule);
			group.actors.remove(actor);
			watched.remove(actor);
			respawnSlots.remove(rule.name);
			bound.put(actor, rule);
			matched.accept(actor);
		});
	}

	private int claimPriority(NameOutlines.Rule rule, NPC actor)
	{
		if (respawnSlots.containsKey(rule.name)) return 2;
		return rule.individual.slot == actor.getIndex() ? 1 : 0;
	}

	private static NPC candidate(IndividualTag tag, Integer respawnSlot, Map<NPC, WorldPoint> locations)
	{
		NPC sameSlot = null;
		NPC nearby = null;
		int count = 0;
		for (Map.Entry<NPC, WorldPoint> entry : locations.entrySet())
		{
			NPC npc = entry.getKey();
			if (tag.instance != npc.getWorldView().isInstance() || tag.anchor.distanceTo(entry.getValue()) > 8) continue;
			count++;
			nearby = npc;
			if (npc.getIndex() == (respawnSlot == null ? tag.slot : respawnSlot))
			{
				if (sameSlot != null) return null;
				sameSlot = npc;
			}
		}
		if (sameSlot != null || respawnSlot != null) return sameSlot;
		return count == 1 && tag.anchor.distanceTo(locations.get(nearby)) <= 2 ? nearby : null;
	}
}
