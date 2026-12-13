package com.anothernpcindicator;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;
import net.runelite.api.NPCComposition;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NpcDirectoryTest
{
	@Test
	public void fuzzySuggestionsPreferExactNamesThenPrefixesAndHandleTyposAndPunctuation()
	{
		List<String> names = List.of("Goblin guard", "Guard dog", "Guard", "General Graardor", "Jal-MejRah", NameOutlines.family("", 12345));
		assertEquals(List.of("Guard", "Guard dog", "Goblin guard"), NpcSearchField.matches("  gua ", names, () -> false));
		assertEquals("Guard", NpcSearchField.matches("GUARD", names, () -> false).get(0));
		assertEquals("Guard", NpcSearchField.matches("gaurd", names, () -> false).get(0));
		assertEquals("General Graardor", NpcSearchField.matches("graador", names, () -> false).get(0));
		assertEquals("General Graardor", NpcSearchField.matches("gen gra", names, () -> false).get(0));
		assertEquals("Jal-MejRah", NpcSearchField.matches("jal mej", names, () -> false).get(0));
		assertTrue(NpcSearchField.matches("123", names, () -> false).isEmpty());
		assertTrue(NpcSearchField.matches("", names, () -> false).isEmpty());
		assertTrue(NpcSearchField.matches("zzzzzzzz", names, () -> false).isEmpty());
	}

	@Test
	public void cancelledSearchStopsAndDiscardsPartialMatches()
	{
		BooleanSupplier cancelled = mock(BooleanSupplier.class);
		when(cancelled.getAsBoolean()).thenReturn(false, true);
		List<String> names = List.of("Guard", "Guard dog", "Goblin guard");
		assertTrue(NpcSearchField.matches("gua", names, cancelled).isEmpty());
		verify(cancelled, times(2)).getAsBoolean();
	}

	@Test
	public void numericInputKeepsOneDefinitionAndNamesIncludeAllMatchingDefinitions()
	{
		Client client = mock(Client.class);
		IndexDataBase config = mock(IndexDataBase.class);
		when(client.getIndexConfig()).thenReturn(config);
		when(config.getFileIds(9)).thenReturn(new int[]{410, 12, 30, 22, 48});
		NPCComposition goblin = mock(NPCComposition.class), guard = mock(NPCComposition.class);
		when(goblin.getName()).thenReturn("Goblin");
		when(guard.getName()).thenReturn("Goblin guard");
		when(client.getNpcDefinition(12)).thenReturn(goblin);
		when(client.getNpcDefinition(410)).thenReturn(goblin);
		when(client.getNpcDefinition(30)).thenReturn(guard);
		NPCComposition parent = mock(NPCComposition.class);
		when(client.getNpcDefinition(22)).thenReturn(parent);
		when(parent.getConfigs()).thenReturn(new int[]{12});
		when(parent.transform()).thenReturn(goblin);
		NPCComposition unnamed = mock(NPCComposition.class);
		when(client.getNpcDefinition(48)).thenReturn(unnamed);
		when(unnamed.getId()).thenReturn(48);
		when(unnamed.getName()).thenReturn("null");

		NpcDirectory index = NpcDirectory.open(client);
		assertEquals("Goblin", index.displayName(client, 22));
		assertTrue(index.buildNextBatch(client));
		assertEquals(NameOutlines.definition(410), index.lookup(client, " 0410 ").name);
		assertEquals("Goblin", index.displayName(client, 410));
		assertEquals(List.of(12, 22, 410), index.lookup(client, "gObLiN").ids);
		assertEquals(List.of(12), index.lookup(client, "12").ids);
		assertEquals(List.of(22), index.lookup(client, "22").ids);
		assertEquals(List.of(30), index.lookup(client, "Goblin guard").ids);
		NpcDirectory.Result withoutName = index.lookup(client, "48");
		assertEquals(List.of(48), withoutName.ids);
		assertEquals("NPC ID 48", NameOutlines.label(withoutName.name));
		assertNotEquals(withoutName.name, NameOutlines.family("Unnamed NPC #48", 30));
		assertNull(index.lookup(client, "Gobl"));
		assertNull(index.lookup(client, "999"));
		assertNull(index.lookup(client, "999999999999999"));
		verify(client, never()).getTopLevelWorldView();
	}
}
