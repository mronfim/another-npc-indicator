package com.anothernpcindicator;

import java.util.function.Predicate;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;

final class NameOutlineMenu
{
	final NPC actor;
	final int id;
	final int form;
	final String name;
	private final Menu menu;
	private final int identifier;
	private final int worldViewId;
	private final String target;
	private final Predicate<NPC> current;
	private int position = -1;

	NameOutlineMenu(Menu menu, MenuEntry examine, NPC actor, Predicate<NPC> current)
	{
		this.menu = menu;
		this.identifier = examine.getIdentifier();
		this.worldViewId = examine.getWorldViewId();
		this.actor = actor;
		this.id = actor.getId();
		this.form = NameOutlines.formId(actor);
		this.name = NameOutlines.family(actor);
		String target = examine.getTarget();
		this.target = target == null || target.isBlank() ? NameOutlines.label(name) : target;
		this.current = current;
	}

	void add(String option, Runnable action)
	{
		// RuneLite displays the last entry first. Insert each action just below the previous one.
		menu.createMenuEntry(position--)
			.setOption(option)
			.setTarget(target)
			.setIdentifier(identifier)
			.setWorldViewId(worldViewId)
			.setType(MenuAction.RUNELITE)
			.onClick(clicked ->
			{
				// An actor can despawn or change form while the menu is open.
				if (current.test(actor) && id == actor.getId() && form == NameOutlines.formId(actor)
					&& name.equalsIgnoreCase(NameOutlines.family(actor)))
				{
					action.run();
				}
			});
	}
}
