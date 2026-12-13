package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static com.anothernpcindicator.HighlightColor.*;
import static com.anothernpcindicator.HighlightStyle.*;
import static org.junit.Assert.*;

public class ImportDialogTest
{
	private static HighlightImport example()
	{
		HighlightShare.Bundle bundle = new HighlightShare.Bundle();
		TagGroup cave = new TagGroup("Cave", "Cave", true);
		bundle.groups.put(cave.name, cave);
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", EnumSet.of(OUTLINE, TRUE_TILE));
		guard.groupId = cave.id;
		guard.setIncludedIds(Set.of(11, 15));
		guard.overrides.put(OUTLINE_BORDER, Color.CYAN);
		guard.overrides.put(TILE_BORDER, Color.YELLOW);
		guard.overrides.put(TILE_FILL, new Color(255, 200, 87, 64));
		bundle.rules.put(guard.name, guard);
		for (String name : List.of("Rat", "Bat", "Goblin"))
		{
			NameOutlines.Rule added = new NameOutlines.Rule(name, Color.WHITE);
			added.groupId = cave.id;
			bundle.rules.put(name, added);
		}
		TagGroup local = new TagGroup("mine", "Cave", true);
		NameOutlines.Rule same = new NameOutlines.Rule("Bat", Color.WHITE);
		same.groupId = local.id;
		NameOutlines.Rule mine = new NameOutlines.Rule("Guard", EnumSet.of(OUTLINE, TRUE_TILE));
		mine.overrides.put(TILE_BORDER, Color.GREEN);
		mine.overrides.put(TILE_FILL, new Color(255, 200, 87, 128));
		mine.visible = false;
		return new HighlightImport(bundle, Map.of("Guard", mine, "Bat", same),
			Map.of(local.id, local, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), Map.of(OUTLINE_BORDER, Color.CYAN));
	}

	@Test
	public void selectionIncludesOnlyCheckedRowsAndRequiresOptInForConflicts() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ImportDialog review = new ImportDialog(example());
			JTable table = (JTable) find(review, "NPCs to import");
			assertEquals(List.of("Rat", "Goblin"), selected(review));
			assertEquals("Keep mine", table.getValueAt(0, 3));
			assertFalse(table.isCellEditable(2, 0));
			table.setValueAt(true, 2, 0);
			assertEquals(false, table.getValueAt(2, 0));
			table.setValueAt(false, 1, 0);
			assertEquals("Skip", table.getValueAt(1, 3));
			assertEquals(List.of("Goblin"), selected(review));
			table.setValueAt(true, 0, 0);
			assertEquals("Replace mine", table.getValueAt(0, 3));
			assertEquals(List.of("Guard", "Goblin"), selected(review));
			assertEquals(1, review.selection().replacements);
			((AbstractButton) find(review, "Clear selection")).doClick(0);
			assertTrue(review.selection().isEmpty());
			assertFalse(review.confirm.isEnabled());
			((AbstractButton) find(review, "Select new")).doClick(0);
			assertEquals(List.of("Rat", "Goblin"), selected(review));
			assertTrue(review.confirm.isEnabled());
		});
	}

	@Test
	public void comparisonShowsResolvedColorsOpacityIdSelectionAndVisibilityForTheFocusedRow() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			ImportDialog review = new ImportDialog(example());
			JTable table = (JTable) find(review, "NPCs to import");
			JTable details = (JTable) find(review, "Highlight comparison");
			ImportComparison model = (ImportComparison) details.getModel();
			assertEquals("Ungrouped", model.getValueAt(0, 1));
			assertEquals("Cave", model.getValueAt(0, 2));
			assertTrue(model.changed(0));
			assertEquals("Hidden", model.getValueAt(1, 1));
			assertEquals("Shown", model.getValueAt(1, 2));
			assertEquals("All matching IDs", model.getValueAt(2, 1));
			assertEquals("11, 15", model.getValueAt(2, 2));
			assertEquals(Color.CYAN, model.getValueAt(4, 1));
			assertFalse(model.changed(4));
			assertTrue(model.changed(6));
			assertTrue(model.changed(7));
			JLabel fill = (JLabel) details.prepareRenderer(details.getCellRenderer(7, 2), 7, 2);
			assertNotNull(fill.getIcon());
			assertTrue(fill.getText().contains("#FFC857"));
			assertTrue(fill.getText().contains("25%"));
			AbstractButton differences = (AbstractButton) find(review, "Differences only");
			differences.doClick(0);
			assertEquals(6, model.getRowCount());
			assertEquals("True tile", model.getValueAt(3, 0));
			assertEquals("Border", model.getValueAt(4, 0));
			assertEquals("Fill", model.getValueAt(5, 0));
			assertEquals("Keep mine", table.getValueAt(0, 3));
			table.setRowSelectionInterval(1, 1);
			assertFalse(differences.isVisible());
			assertNull(model.getValueAt(0, 1));
			assertFalse(model.changed(0));
			assertEquals(Color.WHITE, model.getValueAt(4, 2));
			assertEquals(5, model.getRowCount());
			assertEquals(List.of("Rat", "Goblin"), selected(review));
		});
	}

	@Test
	public void explicitlyEmptyGroupsCanBeImportedWithoutSelectingTags() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightShare.Bundle bundle = new HighlightShare.Bundle();
			bundle.groups.put("Empty", new TagGroup("Empty", "Empty", false));
			ImportDialog review = new ImportDialog(new HighlightImport(bundle, Map.of(), Map.of(), Map.of()));
			assertTrue(review.confirm.isEnabled());
			assertEquals(1, review.selection().addedGroups);
			((AbstractButton) find(review, "Include empty groups (1)")).doClick(0);
			assertTrue(review.selection().isEmpty());
			assertFalse(review.confirm.isEnabled());
		});
	}

	private static List<String> selected(ImportDialog review)
	{
		return review.selection().entries.stream().map(entry -> entry.incoming.name).collect(Collectors.toList());
	}

	private static Component find(Container parent, String name)
	{
		for (Component child : parent.getComponents())
		{
			if ((child instanceof JTable || child instanceof AbstractButton) && name.equals(child.getAccessibleContext().getAccessibleName())) return child;
			if (child instanceof Container)
			{
				Component found = find((Container) child, name);
				if (found != null) return found;
			}
		}
		return null;
	}
}
