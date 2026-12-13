package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicListUI;
import net.runelite.api.NPCComposition;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static com.anothernpcindicator.HighlightStyle.OUTLINE;
import static com.anothernpcindicator.HighlightStyle.TRUE_TILE;
import static com.anothernpcindicator.HighlightColor.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HighlightsPanelTest
{
	@Test
	public void shortSuggestionsFillThePopupAndAlignWithTheInput() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			NpcSearchField field = new NpcSearchField(() -> {});
			JPanel form = new JPanel();
			form.add(field);
			for (int width : new int[]{210, 282})
			{
				form.setSize(width, 30);
				JPopupMenu popup = field.prepareSuggestions(List.of("Relobo Blinyo (logs)", "Reldo"));
				popup.setSize(popup.getPreferredSize());
				layoutTree(popup);
				JList<?> list = (JList<?>) popup.getComponent(0);
				Insets border = popup.getInsets();
				assertEquals(width, popup.getWidth());
				assertEquals(border.left, list.getX());
				assertEquals(width - border.left - border.right, list.getWidth());
				assertEquals(2 * list.getFixedCellHeight(), list.getHeight());
				assertEquals(list.getWidth(), list.getCellBounds(0, 0).width);
				assertEquals(list.getWidth(), list.getCellBounds(1, 1).width);
				assertEquals(1, list.locationToIndex(new Point(list.getWidth() - 1, list.getFixedCellHeight() + 1)));
				DefaultListCellRenderer renderer = (DefaultListCellRenderer) list.getCellRenderer();
				renderer.getListCellRendererComponent(list, "Reldo", 1, false, false);
				assertEquals(field.getInsets().left, list.getX() + renderer.getInsets().left);
				popup = field.prepareSuggestions(List.of());
				assertTrue(hasLabel(popup, "No name matches"));
				assertEquals(0, list.getModel().getSize());
				assertNull(list.getSelectedValue());
				assertEquals(width, popup.getPreferredSize().width);
			}
		});
	}

	@Test
	public void hoveringSuggestionsMovesSelectionWithoutSubmittingAndClickChoosesThePointedRow() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			NpcSearchField field = new NpcSearchField(() -> {});
			JPanel form = new JPanel();
			form.add(field);
			form.setSize(210, 30);
			field.setText("relob");
			List<String> submitted = new ArrayList<>();
			field.addActionListener(e ->
			{
				field.acceptSelection();
				submitted.add(field.getText());
			});
			List<String> options = List.of("Relobo Blinyo (logs)", "Reldo", "Relobo Blinyo (ores)");
			JPopupMenu popup = field.prepareSuggestions(options);
			popup.setSize(popup.getPreferredSize());
			layoutTree(popup);
			JList<?> list = (JList<?>) popup.getComponent(0);
			// Keep Swing's cell layout but leave out its desktop-only shortcut handling.
			list.setUI(new BasicListUI()
			{
				@Override protected void installListeners() {}
			});
			int height = list.getFixedCellHeight();
			assertEquals(0, list.getSelectedIndex());
			MouseEvent mouse = mock(MouseEvent.class);
			when(mouse.getPoint()).thenReturn(new Point(list.getWidth() - 1, height + 1));
			for (MouseMotionListener listener : list.getMouseMotionListeners()) listener.mouseMoved(mouse);
			assertEquals("Reldo", list.getSelectedValue());
			when(mouse.getPoint()).thenReturn(new Point(5, list.getHeight()));
			for (MouseMotionListener listener : list.getMouseMotionListeners()) listener.mouseMoved(mouse);
			assertEquals("Reldo", list.getSelectedValue());
			assertEquals("relob", field.getText());
			assertTrue(submitted.isEmpty());

			when(mouse.getPoint()).thenReturn(new Point(5, 2 * height + 1));
			when(mouse.getButton()).thenReturn(MouseEvent.BUTTON1);
			when(mouse.getID()).thenReturn(MouseEvent.MOUSE_PRESSED);
			for (MouseListener listener : list.getMouseListeners()) listener.mousePressed(mouse);
			assertEquals(List.of("Relobo Blinyo (ores)"), submitted);
			assertNull(list.getSelectedValue());

			field.prepareSuggestions(options);
			when(mouse.getID()).thenReturn(MouseEvent.MOUSE_ENTERED);
			for (MouseListener listener : list.getMouseListeners()) listener.mouseEntered(mouse);
			assertEquals(2, list.getSelectedIndex());
			// A later keyboard selection must take precedence over the last hover.
			list.setSelectedIndex(1);
			field.postActionEvent();
			assertEquals(List.of("Relobo Blinyo (ores)", "Reldo"), submitted);
		});
	}

	@Test
	public void editorJumpRevealsFilteredTagAndAppearanceClipboardIsProfileLocal() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		HighlightsPanel[] holder = new HighlightsPanel[1];
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.BLUE);
		HighlightsPanel.Row source = new HighlightsPanel.Row(guard);
		HighlightsPanel.Row destination = new HighlightsPanel.Row(new NameOutlines.Rule("Cow", Color.GREEN));
		List<HighlightsPanel.Row> rows = List.of(source, destination);
		Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			holder[0] = panel;
			panel.showRules(1, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			assertFalse(button(panel.appearanceMenu(1, destination), "Paste appearance").isEnabled());
			button(panel.appearanceMenu(1, source), "Copy appearance").doClick(0);
			source.rule.overrides.put(OUTLINE_BORDER, Color.RED);
			button(panel.appearanceMenu(1, destination), "Paste appearance").doClick(0);
			verify(plugin).pasteAppearance(eq(1L), eq("Cow"),
				argThat(copy -> copy.overrides.get(OUTLINE_BORDER).equals(Color.BLUE)));
			button(panel, "Collapse group Ungrouped").doClick(0);
			filterField(panel).setText("Cow");
		});
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = holder[0];
			assertNull(button(panel, "Expand Guard"));
			panel.editMatches(1, List.of("Guard"), null);
			assertNotNull(button(panel, "Collapse Guard"));
			assertEquals("", filterField(panel).getText());
			panel.showRules(2, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			assertFalse(button(panel.appearanceMenu(2, destination), "Paste appearance").isEnabled());
		});
	}

	@Test
	public void newProfilesAndEmptyGroupsExplainHowToAddTags() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(mock(AnotherNpcIndicatorPlugin.class),
				mock(ColorPickerManager.class), mock(HighlightShare.class));
			Map<String, TagGroup> groups = new LinkedHashMap<>();
			groups.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			panel.showRules(1, List.of(), Map.of(), groups, BorderWidths.DEFAULTS);
			JScrollPane scroll = sidebar(panel);
			assertTrue(hasLabel(panel, "No highlights yet"));
			assertTrue(hasLabel(panel, "Tag (ANI)"));
			assertTrue(hasLabel(panel, "Tag-all (ANI)"));
			assertNull(button(panel, "Collapse group Ungrouped"));
			assertFalse(filterField(panel).getParent().isVisible());
			AbstractButton newGroup = button(scroll.getColumnHeader(), "New group");
			assertTrue(newGroup.isEnabled());
			assertTrue(newGroup.getParent().isVisible());
			assertTrue(hasLabel(newGroup.getParent(), "Groups"));
			assertFalse(button(scroll.getColumnHeader(), "Export all").isEnabled());
			assertTrue(button(scroll.getColumnHeader(), "Import…").isEnabled());

			TagGroup raid = new TagGroup("raid", "Raid", true);
			groups.put(raid.id, raid);
			panel.showRules(1, List.of(), Map.of(), groups, BorderWidths.DEFAULTS);
			assertTrue(button(scroll.getColumnHeader(), "Export all").isEnabled());
			assertTrue(hasLabel(newGroup.getParent(), "Filter highlights"));
			assertTrue(hasLabel(panel, "Choose this group"));
			button(panel, "Collapse group Raid").doClick(0);
			assertFalse(hasLabel(panel, "Choose this group"));
			NameOutlines.Rule tag = new NameOutlines.Rule("Guard", Color.BLUE);
			tag.groupId = raid.id;
			panel.showRules(1, List.of(new HighlightsPanel.Row(tag)), Map.of(), groups, BorderWidths.DEFAULTS);
			assertTrue(filterField(panel).getParent().isVisible());
			assertFalse(hasLabel(panel, "No highlights yet"));
			assertTrue(hasLabel(panel, "New tags appear here."));
			button(panel, "Expand group Raid").doClick(0);
			assertNotNull(button(panel, "Expand Guard"));
			assertFalse(hasLabel(panel, "Choose this group"));
		});
	}

	@Test
	public void groupPromptsStayWithTheVisibleSidebarWhenTheListIsTall() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			TagGroup group = new TagGroup("raid", "Raid", true);
			List<HighlightsPanel.Row> rows = new ArrayList<>();
			for (int i = 0; i < 40; i++)
			{
				NameOutlines.Rule rule = new NameOutlines.Rule("Guard " + i, Color.RED);
				rule.groupId = group.id;
				rows.add(new HighlightsPanel.Row(rule));
			}
			panel.showRules(1, rows, Map.of(), Map.of(group.id, group), BorderWidths.DEFAULTS);
			panel.getWrappedPanel().setSize(242, 400);
			layoutTree(panel.getWrappedPanel());
			JScrollPane scroll = sidebar(panel);
			assertTrue(panel.getHeight() > 2 * scroll.getHeight());
			AbstractButton create = button(scroll.getColumnHeader(), "New group");
			try (MockedStatic<JOptionPane> dialogs = mockStatic(JOptionPane.class))
			{
				dialogs.when(() -> JOptionPane.showInputDialog(create, "Group name", "New group",
					JOptionPane.PLAIN_MESSAGE, null, null, "")).thenReturn("Cave").thenReturn(null);
				create.doClick(0);
				verify(plugin).nameGroup(1, null, "Cave");
				scroll.getVerticalScrollBar().setValue(600);
				assertEquals(600, scroll.getVerticalScrollBar().getValue());
				create.doClick(0);
				dialogs.verify(() -> JOptionPane.showInputDialog(create, "Group name", "New group",
					JOptionPane.PLAIN_MESSAGE, null, null, ""), times(2));
				button(panel.groupMenu(1, group), "Rename group").doClick(0);
				dialogs.verify(() -> JOptionPane.showInputDialog(scroll, "Group name", "Rename group",
					JOptionPane.PLAIN_MESSAGE, null, null, "Raid"));
				verifyNoMoreInteractions(plugin);
			}
		});
	}

	@Test
	public void clearingTheFilterRestoresScrollAndDisclosuresAfterBrowsingAndEditing() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		NameOutlines.Rule yama = new NameOutlines.Rule("Yama", Color.RED);
		TagGroup raid = new TagGroup("raid", "God Wars", true);
		Map<String, TagGroup> groups = Map.of(raid.id, raid, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		yama.groupId = raid.id;
		NameOutlines.Rule general = new NameOutlines.Rule("General Graardor", Color.GREEN);
		general.groupId = raid.id;
		List<HighlightsPanel.Row> rows = new ArrayList<>();
		rows.add(new HighlightsPanel.Row(yama));
		rows.add(new HighlightsPanel.Row(general));
		rows.add(new HighlightsPanel.Row(new NameOutlines.Rule("Guard", Color.BLUE)));
		Map<HighlightColor, Color> defaults = Map.of(TILE_BORDER, Color.YELLOW, TILE_FILL, Color.GRAY);
		HighlightsPanel[] panels = new HighlightsPanel[1];
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			panels[0] = panel;
			panel.showRules(1, rows, defaults, groups, BorderWidths.DEFAULTS);
			button(panel, "Collapse group God Wars").doClick(0);
			button(panel, "Expand Guard").doClick(0);
			button(panel, "Expand True tile settings for Guard").doClick(0);
			panel.getWrappedPanel().setSize(242, 280);
			layoutTree(panel.getWrappedPanel());
		});
		HighlightsPanel panel = panels[0];
		JScrollPane scroll = sidebar(panel);
		JTextField field = filterField(scroll.getColumnHeader());
		SwingUtilities.invokeAndWait(() ->
		{
			Container header = scroll.getColumnHeader();
			assertTrue(hasLabel(header, "Another NPC Indicator"));
			AbstractButton newGroup = button(header, "New group");
			Container actions = newGroup.getParent();
			JLabel label = (JLabel) ((java.awt.BorderLayout) actions.getLayout()).getLayoutComponent(java.awt.BorderLayout.CENTER);
			assertEquals("Filter highlights", label.getText());
			assertSame(field, label.getLabelFor());
			assertTrue("Filter label fits beside New group", label.getWidth() >= label.getPreferredSize().width);
			assertTrue(label.getX() + label.getWidth() < newGroup.getX());
			AbstractButton add = button(header, "Add");
			AbstractButton imports = button(header, "Import…");
			AbstractButton exports = button(header, "Export all");
			int shareTop = SwingUtilities.convertPoint(imports, 0, 0, scroll).y;
			assertTrue(SwingUtilities.convertPoint(add, 0, add.getHeight(), scroll).y < shareTop);
			assertEquals(shareTop, SwingUtilities.convertPoint(exports, 0, 0, scroll).y);
			int groupTop = SwingUtilities.convertPoint(newGroup, 0, 0, scroll).y;
			int filterTop = SwingUtilities.convertPoint(field, 0, 0, scroll).y;
			assertTrue(shareTop + imports.getHeight() < groupTop);
			assertTrue(groupTop + newGroup.getHeight() < filterTop);
			assertTrue(filterTop + field.getHeight() <= scroll.getViewport().getY());
			scroll.getVerticalScrollBar().setValue(140);
			assertEquals(140, scroll.getVerticalScrollBar().getValue());
			assertEquals(groupTop, SwingUtilities.convertPoint(newGroup, 0, 0, scroll).y);
			assertEquals(filterTop, SwingUtilities.convertPoint(field, 0, 0, scroll).y);
			field.setText(" WArS ");
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertNotNull(button(panel, "Expand Yama · All IDs"));
			assertNotNull(button(panel, "Expand General Graardor · All IDs"));
			assertNull(button(panel, "Collapse group Ungrouped"));
			button(panel, "Expand Yama · All IDs").doClick(0);
			button(panel, "Hide highlights for Yama").doClick(0);
			verify(plugin).setVisible(1, "Yama", false);
			yama.visible = false;
			rows.set(0, new HighlightsPanel.Row(yama));
			panel.showRules(1, rows, defaults, groups, BorderWidths.DEFAULTS);
			assertNotNull(button(panel, "Show highlights for Yama"));
			field.setText("guar");
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertNotNull(button(panel, "Collapse Guard · All IDs"));
			button(panel, "Collapse True tile settings for Guard").doClick(0);
			button(panel, "Collapse Guard · All IDs").doClick(0);
			field.setText("nothing matches");
		});
		SwingUtilities.invokeAndWait(() ->
		{
			layoutTree(panel.getWrappedPanel());
			assertNull(button(panel, "Collapse group God Wars"));
			assertNull(button(panel, "Expand Guard · All IDs"));
			assertEquals(0, scroll.getVerticalScrollBar().getValue());
			assertTrue(hasLabel(panel, "No matching highlights"));
			button(panel, "Clear filter").doClick(0);
		});
		SwingUtilities.invokeAndWait(() -> layoutTree(panel.getWrappedPanel()));
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals("", field.getText());
			assertEquals(140, scroll.getVerticalScrollBar().getValue());
			assertNotNull(button(panel, "Expand group God Wars"));
			assertNotNull(button(panel, "Collapse Guard"));
			assertNotNull(button(panel, "Collapse True tile settings for Guard"));
			button(panel, "Expand group God Wars").doClick(0);
			assertNotNull(button(panel, "Expand Yama"));
			assertNotNull(button(panel, "Show highlights for Yama"));
			verify(plugin, never()).addFromSidebar(any(), anyLong(), anyString());
		});
	}

	private static JTextField filterField(Container parent)
	{
		for (Component child : parent.getComponents())
		{
			if (child instanceof JTextField && "Filter highlights".equals(child.getAccessibleContext().getAccessibleName()))
			{
				return (JTextField) child;
			}
			if (child instanceof Container)
			{
				JTextField found = filterField((Container) child);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static JScrollPane sidebar(HighlightsPanel panel)
	{
		return (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, panel);
	}

	private static JTextField filterField(HighlightsPanel panel)
	{
		return filterField(sidebar(panel).getColumnHeader());
	}

	@Test
	@SuppressWarnings("unchecked")
	public void numericFilterAddsNameMatchesWhenResolvedAndDropsLateProfileResults() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		HighlightsPanel[] panels = new HighlightsPanel[1];
		NameOutlines.Rule exact = new NameOutlines.Rule(NameOutlines.definition(NpcID.YAMA), Color.PINK);
		exact.npcName = "Yama";
		List<HighlightsPanel.Row> rows = List.of(new HighlightsPanel.Row(exact),
			new HighlightsPanel.Row(new NameOutlines.Rule("Yama", Color.GREEN)));
		Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), new HighlightShare(TestJson.GSON));
			panels[0] = panel;
			panel.showRules(1, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			filterField(panel).setText(Integer.toString(NpcID.YAMA));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = panels[0];
			ArgumentCaptor<Consumer<Map<Integer, Set<String>>>> resolved = ArgumentCaptor.forClass(Consumer.class);
			verify(plugin).resolveFilterNames(eq(panel), eq(1L), eq(Set.of(NpcID.YAMA)), resolved.capture());
			assertNotNull(button(panel, "Expand Yama · ID " + NpcID.YAMA));
			assertNull(button(panel, "Expand Yama · All IDs"));
			assertEquals(2, new HighlightShare(TestJson.GSON).decode(panel.encodeSelection(null, null)).rules.size());
			resolved.getValue().accept(Map.of(NpcID.YAMA, Set.of("Yama")));
			assertNotNull(button(panel, "Expand Yama · All IDs"));
			filterField(panel).setText(Integer.toString(NpcID.YAMA_THRONE_OCCUPIED));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = panels[0];
			ArgumentCaptor<Consumer<Map<Integer, Set<String>>>> resolved = ArgumentCaptor.forClass(Consumer.class);
			verify(plugin).resolveFilterNames(eq(panel), eq(1L), eq(Set.of(NpcID.YAMA_THRONE_OCCUPIED)), resolved.capture());
			assertTrue(hasLabel(panel, "Searching highlights"));
			assertFalse(hasLabel(panel, "No matching highlights"));
			panel.showRules(2, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			resolved.getValue().accept(Map.of(NpcID.YAMA_THRONE_OCCUPIED, Set.of("Yama")));
			assertEquals("", filterField(panel).getText());
			assertNotNull(button(panel, "Expand Yama"));
			assertNull(button(panel, "Expand Yama · All IDs"));
		});
	}

	@Test
	public void idChecklistPreservesDraftChoicesAndSavedIdsMissingFromTheCache() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			List<PreviewVariant> variants = List.of(PreviewVariant.idOnly(13), PreviewVariant.idOnly(15));
			HighlightIdSelection draft = new HighlightIdSelection(null, variants);
			assertNull(draft.selection());
			assertFalse(button(draft, "ID 13").isEnabled());
			button(draft, "Only checked IDs").doClick(0);
			assertEquals(Set.of(13, 15), draft.selection());
			button(draft, "ID 13").doClick(0);
			assertEquals(Set.of(15), draft.selection());
			button(draft, "All matching IDs, including future IDs").doClick(0);
			assertNull(draft.selection());
			assertTrue(button(draft, "ID 13").isSelected());
			button(draft, "Only checked IDs").doClick(0);
			assertEquals(Set.of(15), draft.selection());
			button(draft, "Clear").doClick(0);
			assertEquals(Set.of(), draft.selection());
			button(draft, "Check all").doClick(0);
			assertEquals(Set.of(13, 15), draft.selection());
			HighlightIdSelection restored = new HighlightIdSelection(Set.of(10, 15), variants);
			assertTrue(button(restored, "ID 10 · saved").isSelected());
			assertEquals(Set.of(10, 15), restored.selection());
		});
	}

	@Test
	public void singleGroupAndFullExportsContainOnlyTheirSelectedTags() throws Exception
	{
		HighlightShare share = new HighlightShare(TestJson.GSON);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(mock(AnotherNpcIndicatorPlugin.class), mock(ColorPickerManager.class), share);
			TagGroup cave = new TagGroup("cave", "Cave", true);
			TagGroup empty = new TagGroup("bank", "Bank", false);
			NameOutlines.Rule a = new NameOutlines.Rule("Goblin", Color.RED);
			a.setIncludedIds(Set.of(13, 15));
			a.groupId = cave.id;
			NameOutlines.Rule b = new NameOutlines.Rule("Cow", Color.GREEN);
			b.groupId = "deleted";
			NameOutlines.Rule c = new NameOutlines.Rule(new IndividualTag(17, 2, false, new net.runelite.api.coords.WorldPoint(3200, 3200, 0)).key(), Color.PINK);
			c.groupId = cave.id;
			HighlightsPanel.Row goblin = new HighlightsPanel.Row(a);
			HighlightsPanel.Row cow = new HighlightsPanel.Row(b);
			HighlightsPanel.Row individual = new HighlightsPanel.Row(c);
			panel.showRules(1, List.of(goblin, cow, individual), Map.of(OUTLINE_BORDER, Color.BLUE),
				Map.of(cave.id, cave, empty.id, empty, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), BorderWidths.DEFAULTS);
			HighlightShare.Bundle all = share.decode(panel.encodeSelection(null, null));
			assertEquals(Set.of("Goblin", "Cow", c.name), all.rules.keySet());
			assertEquals(Set.of(13, 15), all.rules.get("Goblin").includedIds());
			assertEquals(3, all.groups.size());
			assertEquals("Ungrouped", all.rules.get("Cow").groupId);
			HighlightShare.Bundle group = share.decode(panel.encodeSelection(cave, null));
			assertEquals(Set.of("Goblin", c.name), group.rules.keySet());
			assertEquals(Set.of(13, 15), group.rules.get("Goblin").includedIds());
			assertEquals(Set.of(13, 15), share.decode(panel.encodeSelection(cave, goblin)).rules.get("Goblin").includedIds());
			assertEquals(Set.of("Cave"), group.groups.keySet());
			assertTrue(share.decode(panel.encodeSelection(empty, null)).rules.isEmpty());
			assertEquals(Set.of("Cow"), share.decode(panel.encodeSelection(TagGroup.UNGROUPED, cow)).rules.keySet());
			assertEquals(Set.of(c.name), share.decode(panel.encodeSelection(cave, individual)).rules.keySet());
		});
	}

	@Test
	public void aSingleEditReusesUnrelatedRowsOpenEditorsAndGroupHeaders() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			panel.setPreviewsEnabled(false);
			TagGroup field = new TagGroup("field", "Field", true);
			Map<String, TagGroup> groups = new LinkedHashMap<>();
			groups.put(field.id, field);
			groups.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.GREEN);
			NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.BLUE);
			cow.groupId = field.id;
			panel.showRules(1, List.of(new HighlightsPanel.Row(cow), new HighlightsPanel.Row(guard)),
				Map.of(), groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Guard").doClick(0);
			AbstractButton swatch = button(panel, "Outline border color for Guard");
			AbstractButton header = button(panel, "Collapse group Ungrouped");
			AbstractButton hideCow = button(panel, "Hide highlights for Cow");
			button(panel, "Expand Cow").doClick(0);
			button(panel, "Collapse Outline settings for Cow").doClick(0);
			assertSame(swatch, button(panel, "Outline border color for Guard"));
			cow.visible = false;
			panel.showRules(1, List.of(new HighlightsPanel.Row(cow), new HighlightsPanel.Row(guard)),
				Map.of(), groups, new BorderWidths(new AnotherNpcIndicatorConfig() {}));
			assertSame(swatch, button(panel, "Outline border color for Guard"));
			assertSame(header, button(panel, "Collapse group Ungrouped"));
			assertFalse(SwingUtilities.isDescendingFrom(hideCow, panel));
			button(panel, "Show highlights for Cow").doClick(0);
			verify(plugin).setVisible(1, "Cow", true);
			assertNull(button(panel, "Outline border color for Cow"));
			Map<String, TagGroup> updated = new LinkedHashMap<>(groups);
			updated.put(field.id, new TagGroup(field.id, field.name, false));
			panel.showRules(1, List.of(new HighlightsPanel.Row(cow), new HighlightsPanel.Row(guard)),
				Map.of(), updated, BorderWidths.DEFAULTS);
			assertSame(swatch, button(panel, "Outline border color for Guard"));
			button(panel, "Show group Field").doClick(0);
			verify(plugin).setGroupVisible(1, field.id, true);
			button(panel, "Expand Outline settings for Cow").doClick(0);
			assertEquals(Color.BLUE, ((ColorJButton) button(panel, "Outline border color for Cow")).getColor());
		});
	}

	@Test
	public void inactiveSidebarReleasesPreviewAndRendersLatestSettingsOnceOnActivation() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.RED);
			panel.pauseUpdates();
			panel.showRules(1, List.of(new HighlightsPanel.Row(guard)), Map.of(), groups, BorderWidths.DEFAULTS);
			assertNull(button(panel, "Expand Guard"));
			panel.onActivate();
			button(panel, "Expand Guard").doClick(0);
			layoutPreviews(panel);
			ArgumentCaptor<NpcModelPreview> previews = ArgumentCaptor.forClass(NpcModelPreview.class);
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Guard"), previews.capture());
			panel.onDeactivate();
			assertFalse(previews.getValue().active());
			for (Color color : List.of(Color.ORANGE, Color.BLUE))
			{
				guard.overrides.put(OUTLINE_BORDER, color);
				panel.showRules(1, List.of(new HighlightsPanel.Row(guard)), Map.of(), groups, BorderWidths.DEFAULTS);
			}
			verify(plugin, times(1)).requestModel(any(), anyLong(), anyString(), any());
			panel.onActivate();
			layoutPreviews(panel);
			verify(plugin, times(2)).requestModel(eq(panel), eq(1L), eq("Guard"), any());
			assertEquals(Color.BLUE, ((ColorJButton) button(panel, "Outline border color for Guard")).getColor());
			assertNotNull(button(panel, "Collapse Guard"));
		});
	}

	@Test
	public void groupGuideSpansItsMembersIncludingAnOpenEditor() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(mock(AnotherNpcIndicatorPlugin.class),
				mock(ColorPickerManager.class), mock(HighlightShare.class));
			TagGroup cave = new TagGroup("cave", "Cave", true);
			NameOutlines.Rule bat = new NameOutlines.Rule("Bat", Color.GREEN);
			NameOutlines.Rule rat = new NameOutlines.Rule("Rat", Color.RED);
			bat.groupId = rat.groupId = cave.id;
			NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.BLUE);
			panel.showRules(1, List.of(new HighlightsPanel.Row(bat), new HighlightsPanel.Row(rat),
				new HighlightsPanel.Row(guard)), Map.of(), Map.of(cave.id, cave, TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), BorderWidths.DEFAULTS);
			button(panel, "Expand Bat").doClick(0);
			panel.setSize(210, panel.getPreferredSize().height);
			layoutTree(panel);

			Container tags = button(panel, "Collapse Bat").getParent();
			while (tags != null && !"Highlights in Cave".equals(tags.getAccessibleContext().getAccessibleName()))
			{
				tags = tags.getParent();
			}
			assertNotNull(tags);
			assertTrue(SwingUtilities.isDescendingFrom(button(panel, "Expand Rat"), tags));
			assertFalse(SwingUtilities.isDescendingFrom(button(panel, "Expand Guard"), tags));
			assertFalse(SwingUtilities.isDescendingFrom(button(panel, "Collapse group Cave"), tags));
			Container group = button(panel, "Collapse group Cave").getParent();
			Container row = button(panel, "Collapse Bat").getParent().getParent();
			assertTrue(group.isOpaque());
			assertEquals(ColorScheme.DARKER_GRAY_COLOR, group.getBackground());
			assertEquals(row.getBackground(), group.getBackground());
			assertEquals(row.getInsets(), group.getInsets());
			BufferedImage image = new BufferedImage(tags.getWidth(), tags.getHeight(), BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			try
			{
				tags.printAll(g);
			}
			finally
			{
				g.dispose();
			}
			for (int y = 0; y < image.getHeight(); y++)
			{
				for (int x = 4; x < 8; x++)
				{
					assertEquals(group.getBackground().getRGB(), image.getRGB(x, y));
				}
			}
			button(panel, "Collapse group Cave").doClick(0);
			assertFalse(SwingUtilities.isDescendingFrom(tags, panel));
			assertNotNull(button(panel, "Expand Guard"));
		});
	}

	@Test
	public void draggingWithinTheEditorUsesStableKeysAndSeparateGroupAndNpcLists() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			TagGroup raid = new TagGroup("raid", "Raid", true);
			Map<String, TagGroup> groups = new LinkedHashMap<>();
			groups.put(raid.id, raid);
			groups.put(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			NameOutlines.Rule first = new NameOutlines.Rule("Guard", Color.RED);
			NameOutlines.Rule second = new NameOutlines.Rule(NameOutlines.definition(21), Color.BLUE);
			first.groupId = second.groupId = raid.id;
			HighlightsPanel.Row guard = new HighlightsPanel.Row(first);
			panel.showRules(1, List.of(guard, new HighlightsPanel.Row(second)), Map.of(), groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Guard").doClick(0);
			panel.setSize(242, panel.getPreferredSize().height);
			layoutTree(panel);
			ReorderList tags = (ReorderList) SwingUtilities.getAncestorOfClass(ReorderList.class, button(panel, "Collapse Guard"));
			ReorderList sections = (ReorderList) SwingUtilities.getAncestorOfClass(ReorderList.class, button(panel, "Collapse group Raid"));
			assertNotSame(tags, sections);
			assertEquals(-1, tags.dropPosition(new Point(5, tags.getHeight() + 30)));
			tags.moveItem(0, tags.dropPosition(new Point(10, tags.getHeight() - 1)));
			verify(plugin).reorderTags(1, "raid", List.of(second.name, first.name));
			sections.moveItem(1, sections.dropPosition(new Point(10, 0)));
			verify(plugin).reorderGroups(1, List.of("ungrouped", "raid"));
			assertNotNull(button(panel.groupMenu(1, raid), "Remove group, keep tags…"));
			assertNotNull(button(panel.groupMenu(1, raid), "Delete group and tags…"));
			assertNull(button(panel.groupMenu(1, TagGroup.UNGROUPED), "Delete group and tags…"));
			assertNotNull(button(panel.appearanceMenu(1, guard), "Delete tag…"));
		});
	}

	@Test
	public void deletionConfirmsAllGroupMembersEvenWhileFilteringAndCancelKeepsTheTag() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		HighlightsPanel[] holder = new HighlightsPanel[1];
		TagGroup group = new TagGroup("raid", "Raid", true);
		NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.RED);
		NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.BLUE);
		guard.groupId = cow.groupId = group.id;
		HighlightsPanel.Row single = new HighlightsPanel.Row(guard);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			holder[0] = panel;
			panel.showRules(1, List.of(single, new HighlightsPanel.Row(cow)), Map.of(), Map.of(group.id, group), BorderWidths.DEFAULTS);
			filterField(panel).setText("Guard");
		});
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = holder[0];
			assertNull(button(panel, "Expand Cow · All IDs"));
			JScrollPane scroll = sidebar(panel);
			try (MockedStatic<JOptionPane> prompts = mockStatic(JOptionPane.class))
			{
				prompts.when(() -> JOptionPane.showOptionDialog(eq(scroll), any(), anyString(), anyInt(), anyInt(),
					isNull(), any(Object[].class), eq("Cancel"))).thenReturn(1, 0, 0);
				AbstractButton delete = button(panel.appearanceMenu(1, single), "Delete tag…");
				delete.doClick(0);
				verify(plugin, never()).remove(anyLong(), anyString());
				delete.doClick(0);
				verify(plugin).remove(1, "Guard");
				button(panel.groupMenu(1, group), "Delete group and tags…").doClick(0);
				verify(plugin).deleteGroup(1, group, Set.of("Guard", "Cow"));
				prompts.verify(() -> JOptionPane.showOptionDialog(eq(scroll), contains("2 tags"), eq("Delete group and tags"),
					anyInt(), anyInt(), isNull(), any(Object[].class), eq("Cancel")));
			}
		});
	}

	@Test
	public void moveMenuAndGroupHeaderOperateIndependentlyOfTheNpcEditor() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			TagGroup raid = new TagGroup("raid", "Raid", true);
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED, raid.id, raid);
			NameOutlines.Rule goblin = new NameOutlines.Rule("Goblin", Color.CYAN);
			panel.showRules(1, List.of(new HighlightsPanel.Row(goblin)), Map.of(), groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Goblin").doClick(0);
			JComboBox<?> assignment = findCombo(panel, "Group for Goblin");
			assertEquals(TagGroup.UNGROUPED, assignment.getSelectedItem());
			assignment.setSelectedItem(raid);
			verify(plugin).moveToGroup(1, "Goblin", raid.id);
			goblin.groupId = raid.id;
			panel.showRules(1, List.of(new HighlightsPanel.Row(goblin)), Map.of(), groups, BorderWidths.DEFAULTS);
			assertEquals(raid, findCombo(panel, "Group for Goblin").getSelectedItem());
			button(panel, "Collapse group Raid").doClick(0);
			assertNull(button(panel, "Collapse Goblin"));
			button(panel, "Hide group Raid").doClick(0);
			verify(plugin).setGroupVisible(1, raid.id, false);
			button(panel, "Expand group Raid").doClick(0);
			assertNotNull(button(panel, "Collapse Goblin"));
		});
	}

	private static JComboBox<?> findCombo(Container parent, String label)
	{
		for (Component item : parent.getComponents())
		{
			if (item instanceof JComboBox && label.equals(item.getAccessibleContext().getAccessibleName()))
			{
				return (JComboBox<?>) item;
			}
			if (item instanceof Container)
			{
				JComboBox<?> combo = findCombo((Container) item, label);
				if (combo != null)
				{
					return combo;
				}
			}
		}
		return null;
	}

	@Test
	public void choosingAnotherModelReloadsOnlyThePreviewAndIgnoresLateResults() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			NameOutlines.Rule rule = new NameOutlines.Rule("Yama", Color.RED);
			panel.showRules(1L, List.of(new HighlightsPanel.Row(rule)), Map.of(), groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Yama").doClick(0);
			layoutPreviews(panel);
			ArgumentCaptor<NpcModelPreview> requested = ArgumentCaptor.forClass(NpcModelPreview.class);
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Yama"), requested.capture());
			NpcModelPreview oldPreview = requested.getValue();
			NPCComposition boss = mock(NPCComposition.class), throne = mock(NPCComposition.class);
			when(boss.getId()).thenReturn(NpcID.YAMA);
			when(throne.getId()).thenReturn(NpcID.YAMA_THRONE_OCCUPIED);
			List<PreviewVariant> choices = List.of(PreviewVariant.of(boss, false), PreviewVariant.of(throne, false));
			oldPreview.showVariants(choices);
			JComboBox<?> picker = findCombo(panel, "Preview model");
			assertSame(PreviewVariant.AUTOMATIC, picker.getSelectedItem());
			picker.setSelectedItem(choices.get(1));
			verify(plugin).setPreviewVariant(1L, "Yama", NpcID.YAMA_THRONE_OCCUPIED);
			rule.previewId = NpcID.YAMA_THRONE_OCCUPIED;
			panel.showRules(1L, List.of(new HighlightsPanel.Row(rule)), Map.of(), groups, BorderWidths.DEFAULTS);
			assertFalse(oldPreview.active());
			oldPreview.showMesh(null);
			layoutPreviews(panel);
			verify(plugin, times(2)).requestModel(eq(panel), eq(1L), eq("Yama"), requested.capture());
			requested.getValue().showVariants(choices);
			JComboBox<?> fresh = findCombo(panel, "Preview model");
			assertSame(choices.get(1), fresh.getSelectedItem());
			fresh.setSelectedItem(PreviewVariant.AUTOMATIC);
			verify(plugin).setPreviewVariant(1L, "Yama", null);
			verifyNoMoreInteractions(plugin);
		});
	}

	@Test
	public void disablingPreviewsReleasesModelsAndKeepsIdsAndColorsEditable() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			NameOutlines.Rule rule = new NameOutlines.Rule("Yama", Color.GREEN);
			rule.previewId = NpcID.YAMA;
			rule.setIncludedIds(Set.of());
			panel.setPreviewsEnabled(false);
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), Map.of(),
				Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), BorderWidths.DEFAULTS);
			button(panel, "Expand Yama").doClick(0);
			verifyNoInteractions(plugin);
			assertNotNull(button(panel, "Outline border color for Yama"));
			button(panel, "Highlight IDs · None").doClick(0);
			ArgumentCaptor<HighlightsPanel.IdRequest> ids = ArgumentCaptor.forClass(HighlightsPanel.IdRequest.class);
			verify(plugin).chooseHighlightIds(eq(panel), ids.capture());
			assertTrue(panel.isChoosingIds(ids.getValue()));
			JScrollPane scroll = sidebar(panel);
			try (MockedStatic<JOptionPane> dialog = mockStatic(JOptionPane.class))
			{
				dialog.when(() -> JOptionPane.showOptionDialog(eq(scroll), any(HighlightIdSelection.class), anyString(),
					anyInt(), anyInt(), isNull(), any(Object[].class), any())).thenAnswer(call ->
				{
					button(call.getArgument(1, HighlightIdSelection.class), "All matching IDs, including future IDs").doClick(0);
					return 0;
				});
				panel.reviewHighlightIds(ids.getValue(), List.of(PreviewVariant.idOnly(NpcID.YAMA)));
			}
			verify(plugin).setHighlightIds(panel, 1, "Yama", Set.of(), null);
			assertFalse(panel.isChoosingIds(ids.getValue()));
			panel.setPreviewsEnabled(true);
			layoutPreviews(panel);
			ArgumentCaptor<NpcModelPreview> previews = ArgumentCaptor.forClass(NpcModelPreview.class);
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Yama"), previews.capture());
			NpcModelPreview preview = previews.getValue();
			assertEquals(rule.previewId, preview.preferredId);
			int normalHeight = preview.getPreferredSize().height;
			preview.showMesh(null);
			assertTrue(preview.getPreferredSize().height < normalHeight);
			button(preview, "Retry preview").doClick(0);
			assertTrue(preview.getPreferredSize().height >= NpcPreviewScene.HEIGHT);
			panel.setPreviewsEnabled(false);
			assertFalse(preview.active());
			assertFalse(SwingUtilities.isDescendingFrom(preview, panel));
			assertNotNull(button(panel, "Collapse Yama"));
			assertNotNull(button(panel, "Highlight IDs · None"));
			verify(plugin, times(2)).requestModel(eq(panel), eq(1L), eq("Yama"), same(preview));
		});
	}

	@Test
	public void largeGroupsStartCollapsedLoadInSectionsAndRevealMatchesBeyondTheFirstSection() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			panel.setPreviewsEnabled(false);
			List<HighlightsPanel.Row> rows = new ArrayList<>();
			for (int i = 0; i < 401; i++) rows.add(new HighlightsPanel.Row(new NameOutlines.Rule("Guard " + i, Color.RED)));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			panel.showRules(1, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			assertNull(button(panel, "Expand Guard 0"));
			button(panel, "Expand group Ungrouped").doClick(0);
			assertNotNull(button(panel, "Expand Guard 199"));
			assertNull(button(panel, "Expand Guard 200"));
			button(panel, "Show 200 more (200 of 401)").doClick(0);
			assertNotNull(button(panel, "Expand Guard 200"));
			assertNull(button(panel, "Expand Guard 400"));
			panel.editMatches(1, List.of("Guard 400"), null);
			assertNotNull(button(panel, "Collapse Guard 400"));
			panel.showRules(1, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			assertNotNull(button(panel, "Collapse Guard 400"));
			panel.shutDown();
		});
	}

	@Test
	public void tenExpandedEditorsRequestOnlyTheVisibleModelAndSkipIntermediateScrollPositions() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		HighlightsPanel[] panels = new HighlightsPanel[1];
		SwingUtilities.invokeAndWait(() -> panels[0] = expandedEditors(plugin));
		HighlightsPanel panel = panels[0];
		ArgumentCaptor<NpcModelPreview> requested = ArgumentCaptor.forClass(NpcModelPreview.class);
		SwingUtilities.invokeAndWait(() ->
		{
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Guard 0"), requested.capture());
			verifyNoMoreInteractions(plugin);
			for (int i = 1; i < 10; i++) scrollToEditor(panel, i);
		});
		NpcModelPreview first = requested.getValue();
		SwingUtilities.invokeAndWait(() ->
		{
			assertTrue(first.active());
			assertEquals(1, first.generation());
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Guard 9"), any());
			verifyNoMoreInteractions(plugin);
			scrollToEditor(panel, 0);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			verify(plugin, times(2)).requestModel(panel, 1L, "Guard 0", first);
			panel.shutDown();
			assertFalse(first.active());
		});
	}

	@Test
	public void scrollingBackReusesRecentScenesAndEvictsOnlyTheOldestCompletedModel() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = expandedEditors(plugin);
			List<NpcModelPreview> loaded = new ArrayList<>();
			for (int i = 0; i < 6; i++)
			{
				scrollToEditor(panel, i);
				panel.updateVisiblePreviews();
				ArgumentCaptor<NpcModelPreview> requested = ArgumentCaptor.forClass(NpcModelPreview.class);
				verify(plugin).requestModel(eq(panel), eq(1L), eq("Guard " + i), requested.capture());
				loaded.add(requested.getValue());
				requested.getValue().showScene(i, mock(NpcPreviewScene.class));
			}
			assertFalse(loaded.get(0).hasScene());
			for (int i = 1; i < 6; i++) assertTrue(loaded.get(i).hasScene());
			scrollToEditor(panel, 1);
			panel.updateVisiblePreviews();
			verifyNoMoreInteractions(plugin);
			scrollToEditor(panel, 0);
			panel.updateVisiblePreviews();
			verify(plugin, times(2)).requestModel(panel, 1L, "Guard 0", loaded.get(0));
			assertTrue(loaded.get(1).hasScene());
			assertFalse(loaded.get(2).hasScene());
			panel.onDeactivate();
			assertTrue(loaded.stream().noneMatch(NpcModelPreview::hasScene));
		});
	}

	private static HighlightsPanel expandedEditors(AnotherNpcIndicatorPlugin plugin)
	{
		HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
		List<HighlightsPanel.Row> rows = new ArrayList<>();
		for (int i = 0; i < 10; i++) rows.add(new HighlightsPanel.Row(new NameOutlines.Rule("Guard " + i, Color.RED)));
		panel.showRules(1, rows, Map.of(), Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED), BorderWidths.DEFAULTS);
		for (int i = 0; i < 10; i++) button(panel, "Expand Guard " + i).doClick(0);
		panel.getWrappedPanel().setSize(242, 420);
		layoutTree(panel.getWrappedPanel());
		return panel;
	}

	private static void scrollToEditor(HighlightsPanel panel, int id)
	{
		JScrollPane scroll = sidebar(panel);
		int y = SwingUtilities.convertPoint(button(panel, "Collapse Guard " + id), 0, 0, scroll.getViewport().getView()).y;
		scroll.getVerticalScrollBar().setValue(y);
	}

	@Test
	public void previewsLoadOncePerOpenEditorAndExpireOnCollapseOrProfileChange() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, mock(ColorPickerManager.class), mock(HighlightShare.class));
			NameOutlines.Rule rule = new NameOutlines.Rule("Guard", Color.GREEN);
			List<HighlightsPanel.Row> rows = List.of(new HighlightsPanel.Row(rule));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			panel.showRules(1, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			verifyNoInteractions(plugin);
			button(panel, "Expand Guard").doClick(0);
			layoutPreviews(panel);
			ArgumentCaptor<NpcModelPreview> requested = ArgumentCaptor.forClass(NpcModelPreview.class);
			panel.showRules(1, rows, Map.of(OUTLINE_BORDER, Color.BLUE), groups, BorderWidths.DEFAULTS);
			layoutPreviews(panel);
			verify(plugin).requestModel(eq(panel), eq(1L), eq("Guard"), requested.capture());
			NpcModelPreview first = requested.getValue();
			assertTrue(first.active());
			button(panel, "Highlight IDs · All").doClick(0);
			ArgumentCaptor<HighlightsPanel.IdRequest> ids = ArgumentCaptor.forClass(HighlightsPanel.IdRequest.class);
			verify(plugin).chooseHighlightIds(eq(panel), ids.capture());
			assertTrue(panel.isChoosingIds(ids.getValue()));
			button(panel, "Collapse group Ungrouped").doClick(0);
			assertFalse(panel.isChoosingIds(ids.getValue()));
			assertFalse(first.active());
			button(panel, "Expand group Ungrouped").doClick(0);
			layoutPreviews(panel);
			verify(plugin, times(2)).requestModel(eq(panel), eq(1L), eq("Guard"), requested.capture());
			NpcModelPreview second = requested.getValue();
			assertNotSame(first, second);
			assertTrue(second.active());
			panel.showRules(2, rows, Map.of(), groups, BorderWidths.DEFAULTS);
			assertFalse(second.active());
			assertNull(button(panel, "Collapse Guard"));
		});
	}

	@Test
	@SuppressWarnings("unchecked")
	public void editorKeepsExpansionAcrossEditsAndSendsEachChangeToItsStyle() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		ColorPickerManager pickers = mock(ColorPickerManager.class);
		RuneliteColorPicker picker = mock(RuneliteColorPicker.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, pickers, mock(HighlightShare.class));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			Map<HighlightColor, Color> defaults = Map.of(OUTLINE_BORDER, Color.CYAN, TILE_BORDER, Color.YELLOW, TILE_FILL, Color.GRAY);
			NameOutlines.Rule rule = new NameOutlines.Rule("Goblin", Color.PINK);
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			assertNull(button(panel, "Outline"));
			button(panel, "Expand Goblin").doClick(0);
			assertTrue(button(panel, "Outline").isSelected());
			ColorJButton swatch = (ColorJButton) button(panel, "Outline border color for Goblin");
			assertEquals(Color.PINK, swatch.getColor());
			assertNull(button(panel, "True tile border color for Goblin"));
			button(panel, "True tile").doClick(0);
			verify(plugin).setStyleEnabled(1, "Goblin", TRUE_TILE, true);
			rule.enabled.add(TRUE_TILE);
			rule.overrides.put(TILE_BORDER, Color.YELLOW);
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			assertNull(button(panel, "True tile border color for Goblin"));
			button(panel, "Expand True tile settings for Goblin").doClick(0);
			for (int width : new int[]{210, 242})
			{
				panel.setSize(width, panel.getPreferredSize().height);
				layoutTree(panel);
				Component outline = button(panel, "Outline border color for Goblin");
				int column = SwingUtilities.convertPoint(outline, 0, 0, panel).x;
				for (String label : List.of("Outline border", "True tile border", "True tile fill"))
				{
					Component color = button(panel, label + " color for Goblin");
					assertEquals(new Dimension(36, 18), color.getSize());
					assertEquals(column, SwingUtilities.convertPoint(color, 0, 0, panel).x);
				}
			}
			when(pickers.create(panel, Color.YELLOW, "Goblin · True tile border", false)).thenReturn(picker);
			assertEquals(Color.GRAY, ((ColorJButton) button(panel, "True tile fill color for Goblin")).getColor());
			assertFalse(button(panel, "Using plugin default for True tile fill").isEnabled());
			button(panel, "Use plugin default for True tile border").doClick(0);
			verify(plugin).changeColor(1, "Goblin", TILE_BORDER, null, true);
			button(panel, "True tile border color for Goblin").doClick(0);
			ArgumentCaptor<Consumer<Color>> preview = ArgumentCaptor.forClass(Consumer.class);
			ArgumentCaptor<Consumer<Color>> commit = ArgumentCaptor.forClass(Consumer.class);
			verify(picker).setOnColorChange(preview.capture());
			verify(picker).setOnClose(commit.capture());
			Color translucentYellow = new Color(255, 255, 0, 63);
			preview.getValue().accept(translucentYellow);
			commit.getValue().accept(translucentYellow);
			verify(plugin).changeColor(1, "Goblin", TILE_BORDER, translucentYellow, false);
			verify(plugin).changeColor(1, "Goblin", TILE_BORDER, translucentYellow, true);
			// A late focus-lost event may deliver the hex value again after the dialog closes.
			preview.getValue().accept(Color.MAGENTA);
			RuneliteColorPicker fillPicker = mock(RuneliteColorPicker.class);
			when(pickers.create(panel, Color.GRAY, "Goblin · True tile fill", false)).thenReturn(fillPicker);
			button(panel, "True tile fill color for Goblin").doClick(0);
			preview.getValue().accept(Color.MAGENTA);
			commit.getValue().accept(Color.MAGENTA);
			verify(plugin, never()).changeColor(eq(1L), anyString(), any(), eq(Color.MAGENTA), anyBoolean());
			assertEquals(Color.GRAY, ((ColorJButton) button(panel, "True tile fill color for Goblin")).getColor());
			verify(fillPicker).setOnClose(commit.capture());
			commit.getValue().accept(Color.GRAY);
			// Opening an inherited swatch to inspect it keeps it linked to settings.
			verify(plugin).changeColor(1, "Goblin", TILE_FILL, null, false);
			verify(plugin, never()).changeColor(eq(1L), eq("Goblin"), eq(TILE_FILL), any(), eq(true));
			button(panel, "Outline").doClick(0);
			verify(plugin).setStyleEnabled(1, "Goblin", OUTLINE, false);
			button(panel, "Collapse Goblin").doClick(0);
			assertNull(button(panel, "Outline"));
			AbstractButton hide = button(panel, "Hide highlights for Goblin");
			assertNotNull(hide.getIcon());
			hide.doClick(0);
			verify(plugin).setVisible(1, "Goblin", false);
			rule.visible = false;
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			AbstractButton show = button(panel, "Show highlights for Goblin");
			assertNotNull(show.getIcon());
			assertNotSame(hide.getIcon(), show.getIcon());
			show.doClick(0);
			verify(plugin).setVisible(1, "Goblin", true);
			button(panel, "Expand Goblin").doClick(0);
			panel.showRules(2, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			assertNull(button(panel, "True tile"));
		});
	}

	@Test
	@SuppressWarnings("unchecked")
	public void disabledStyleColorsCanBeEditedAndDisclosureIsLocalToEachTag() throws Exception
	{
		AnotherNpcIndicatorPlugin plugin = mock(AnotherNpcIndicatorPlugin.class);
		ColorPickerManager pickers = mock(ColorPickerManager.class);
		RuneliteColorPicker picker = mock(RuneliteColorPicker.class);
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(plugin, pickers, mock(HighlightShare.class));
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			Map<HighlightColor, Color> defaults = Map.of(TILE_BORDER, Color.YELLOW, TILE_FILL, Color.GRAY);
			NameOutlines.Rule guard = new NameOutlines.Rule("Guard", Color.BLUE);
			NameOutlines.Rule cow = new NameOutlines.Rule("Cow", Color.PINK);
			List<HighlightsPanel.Row> rows = List.of(new HighlightsPanel.Row(guard), new HighlightsPanel.Row(cow));
			panel.showRules(1, rows, defaults, groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Guard").doClick(0);
			button(panel, "Expand True tile settings for Guard").doClick(0);
			assertFalse(button(panel, "True tile").isSelected());
			button(panel, "Collapse Outline settings for Guard").doClick(0);
			assertTrue(button(panel, "Outline").isSelected());
			assertNull(button(panel, "Outline border color for Guard"));
			when(pickers.create(panel, Color.GRAY, "Guard · True tile fill", false)).thenReturn(picker);
			button(panel, "True tile fill color for Guard").doClick(0);
			Color custom = new Color(130, 90, 20, 70);
			when(picker.getSelectedColor()).thenReturn(custom);
			panel.showRules(1, rows, defaults, groups, BorderWidths.DEFAULTS);
			assertEquals(custom, ((ColorJButton) button(panel, "True tile fill color for Guard")).getColor());
			ArgumentCaptor<Consumer<Color>> close = ArgumentCaptor.forClass(Consumer.class);
			verify(picker).setOnClose(close.capture());
			close.getValue().accept(custom);
			verify(plugin).changeColor(1L, "Guard", TILE_FILL, custom, true);
			verify(plugin, never()).setStyleEnabled(anyLong(), anyString(), any(), anyBoolean());
			button(panel, "Collapse Guard").doClick(0);
			button(panel, "Expand Cow").doClick(0);
			assertNull(button(panel, "True tile fill color for Cow"));
			button(panel, "Expand Guard").doClick(0);
			assertNotNull(button(panel, "True tile fill color for Guard"));
			assertNull(button(panel, "Outline border color for Guard"));
			panel.showRules(2, rows, defaults, groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Guard").doClick(0);
			assertNull(button(panel, "True tile fill color for Guard"));
			assertNotNull(button(panel, "Outline border color for Guard"));
		});
	}

	@Test
	public void trueTileGuideSpansBorderAndFillWhileExpanded() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			HighlightsPanel panel = new HighlightsPanel(mock(AnotherNpcIndicatorPlugin.class),
				mock(ColorPickerManager.class), mock(HighlightShare.class));
			NameOutlines.Rule rule = new NameOutlines.Rule("Guard", Color.BLUE);
			rule.enabled.add(TRUE_TILE);
			Map<String, TagGroup> groups = Map.of(TagGroup.UNGROUPED.id, TagGroup.UNGROUPED);
			Map<HighlightColor, Color> defaults = Map.of(TILE_BORDER, Color.YELLOW, TILE_FILL, Color.GRAY);
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			button(panel, "Expand Guard").doClick(0);
			Container style = button(panel, "True tile").getParent();
			style.setSize(210, style.getPreferredSize().height);
			layoutTree(style);
			BufferedImage image = new BufferedImage(style.getWidth(), style.getHeight(), BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = image.createGraphics();
			try
			{
				style.printAll(graphics);
			}
			finally
			{
				graphics.dispose();
			}
			AbstractButton border = button(style, "True tile border color for Guard");
			AbstractButton fill = button(style, "True tile fill color for Guard");
			int first = SwingUtilities.convertPoint(border, 0, 0, style).y;
			int last = SwingUtilities.convertPoint(fill, 0, fill.getHeight() - 1, style).y;
			for (int y = first; y <= last; y++)
			{
				assertEquals(ColorScheme.MEDIUM_GRAY_COLOR.getRGB(), image.getRGB(8, y));
				assertNotEquals(image.getRGB(8, y), image.getRGB(9, y));
			}
			rule.enabled.remove(TRUE_TILE);
			panel.showRules(1, List.of(new HighlightsPanel.Row(rule)), defaults, groups, BorderWidths.DEFAULTS);
			assertFalse(button(panel, "True tile").isSelected());
			assertNotNull(button(panel, "True tile fill color for Guard"));
			button(panel, "Collapse True tile settings for Guard").doClick(0);
			assertNull(button(panel, "True tile fill color for Guard"));
			AbstractButton unchecked = button(panel, "True tile");
			assertEquals(unchecked.getPreferredSize().height, unchecked.getParent().getPreferredSize().height);
		});
	}

	private static boolean hasLabel(Container parent, String text)
	{
		for (Component child : parent.getComponents())
		{
			if (child instanceof JLabel && ((JLabel) child).getText().contains(text)) return true;
			if (child instanceof Container && hasLabel((Container) child, text)) return true;
		}
		return false;
	}

	static void layoutPreviews(HighlightsPanel panel)
	{
		panel.getWrappedPanel().setSize(242, 800);
		layoutTree(panel.getWrappedPanel());
		panel.updateVisiblePreviews();
	}

	private static void layoutTree(Container parent)
	{
		parent.doLayout();
		for (Component child : parent.getComponents())
		{
			if (child instanceof Container)
			{
				layoutTree((Container) child);
			}
		}
	}

	private static AbstractButton button(Container parent, String label)
	{
		for (Component child : parent.getComponents())
		{
			if (child instanceof AbstractButton)
			{
				AbstractButton button = (AbstractButton) child;
				if (label.equals(button.getText()) || label.equals(button.getToolTipText())
					|| label.equals(button.getAccessibleContext().getAccessibleName()))
				{
					return button;
				}
			}
			else if (child instanceof Container)
			{
				AbstractButton found = button((Container) child, label);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}
}
