package com.anothernpcindicator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.*;

public class NameOutlineMenuTest
{
	@Test
	@SuppressWarnings("unchecked")
	public void flatActionsStayAboveEachExamineAndPreserveOtherPluginsAndStackedTargets()
	{
		NPC first = mock(NPC.class), second = mock(NPC.class);
		when(first.getName()).thenReturn("Goblin");
		when(second.getName()).thenReturn("Goblin");
		String colored = "<col=ffff00>Goblin<col=00ff00>  (level-5)";
		MenuEntry cancel = mock(MenuEntry.class), attack = mock(MenuEntry.class);
		MenuEntry examine = mock(MenuEntry.class), secondExamine = mock(MenuEntry.class);
		when(examine.getTarget()).thenReturn(colored);
		when(examine.getIdentifier()).thenReturn(41);
		when(examine.getWorldViewId()).thenReturn(7);
		when(secondExamine.getTarget()).thenReturn("<col=ffff00>Goblin");
		when(secondExamine.getIdentifier()).thenReturn(42);
		when(secondExamine.getWorldViewId()).thenReturn(8);
		MenuEntry foreign = mock(MenuEntry.class), another = mock(MenuEntry.class);
		Menu root = mock(Menu.class);
		List<MenuEntry> entries = new ArrayList<>(List.of(cancel, examine, foreign));
		List<MenuEntry> actions = new ArrayList<>();
		when(root.createMenuEntry(anyInt())).thenAnswer(call ->
		{
			int index = call.getArgument(0);
			MenuEntry action = mock(MenuEntry.class, RETURNS_SELF);
			entries.add(index < 0 ? entries.size() + index + 1 : index, action);
			actions.add(action);
			return action;
		});
		Runnable selectId = mock(Runnable.class), selectName = mock(Runnable.class), open = mock(Runnable.class);
		NameOutlineMenu firstMenu = new NameOutlineMenu(root, examine, first, npc -> npc == first);
		firstMenu.add("Tag (ANI)", selectId);
		firstMenu.add("Tag-all (ANI)", selectName);
		entries.add(another);
		entries.add(secondExamine);
		new NameOutlineMenu(root, secondExamine, second, npc -> npc == second).add("Edit tag (ANI)", open);
		entries.add(attack);
		Collections.reverse(entries);
		MenuEntry tag = actions.get(0), tagAll = actions.get(1), edit = actions.get(2);
		assertEquals(List.of(attack, edit, secondExamine, another, tag, tagAll, foreign, examine, cancel), entries);
		verifyNoInteractions(foreign, another, attack, cancel);
		verify(tag).setIdentifier(41);
		verify(tag).setWorldViewId(7);
		verify(tagAll).setIdentifier(41);
		verify(tagAll).setWorldViewId(7);
		verify(edit).setIdentifier(42);
		verify(edit).setWorldViewId(8);
		verify(tag).setOption("Tag (ANI)");
		verify(tag).setTarget(colored);
		verify(tagAll).setOption("Tag-all (ANI)");
		verify(tagAll).setTarget(colored);
		verify(edit).setOption("Edit tag (ANI)");
		verify(edit).setTarget("<col=ffff00>Goblin");
		for (MenuEntry action : actions)
		{
			verify(action, never()).createSubMenu();
			verify(action).setType(MenuAction.RUNELITE);
			ArgumentCaptor<Consumer<MenuEntry>> click = ArgumentCaptor.forClass(Consumer.class);
			verify(action).onClick(click.capture());
			click.getValue().accept(action);
		}
		verify(selectId).run();
		verify(selectName).run();
		verify(open).run();
	}
}
