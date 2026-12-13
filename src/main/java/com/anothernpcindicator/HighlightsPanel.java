package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.WindowEvent;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.PluginErrorPanel;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.ImageUtil;

final class HighlightsPanel extends PluginPanel
{
	private static final int OFFSCREEN_SCENES = 4;
	private static final int LARGE_GROUP = 200;
	private final Set<String> largeGroups = new HashSet<>();
	private static final String EYE_ICONS = "/net/runelite/client/plugins/loottracker/";
	private static final ImageIcon VISIBLE = new ImageIcon(ImageUtil.loadImageResource(HighlightsPanel.class, EYE_ICONS + "visible_icon.png"));
	private static final ImageIcon HIDDEN = new ImageIcon(ImageUtil.loadImageResource(HighlightsPanel.class, EYE_ICONS + "invisible_icon.png"));
	private static final Border STYLE_GUIDE = BorderFactory.createCompoundBorder(
		new EmptyBorder(2, 8, 0, 0), BorderFactory.createMatteBorder(0, 1, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR));
	private static final Color SECTION_DIVIDER_COLOR = ColorScheme.DARKER_GRAY_HOVER_COLOR;
	private static final Color ROW_BACKGROUND = ColorScheme.DARKER_GRAY_COLOR;
	private static final Border ROW_PADDING = new EmptyBorder(5, 6, 5, 6);
	private static final Border GROUP_GUIDE = BorderFactory.createCompoundBorder(
		new EmptyBorder(0, 4, 0, 0), BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 4, 0, 0, ROW_BACKGROUND), new EmptyBorder(3, 3, 0, 0)));
	private final AnotherNpcIndicatorPlugin plugin;
	private final ColorPickerManager colorPickers;
	private final HighlightShare sharing;
	private final JPanel rows = new JPanel(new BorderLayout());
	// Size both label columns to "Border", the wider of the Border and Fill labels.
	private final Dimension colorLabelSize = new JLabel("Border").getPreferredSize();
	private ViewState unfilteredView = new ViewState();
	private ViewState view = unfilteredView;
	private final JLabel filterLabel = new JLabel("Filter highlights");
	private final JTextField filterField = new JTextField();
	private final JButton clearFilter = new JButton("×");
	private final JPanel filterRow = new JPanel(new BorderLayout(4, 0));
	private HighlightFilter filter = new HighlightFilter("");
	private final Map<Integer, Set<String>> filterNames = new HashMap<>();
	private boolean filterQueued;
	private int unfilteredScroll;
	private final Map<String, NpcModelPreview> previews = new HashMap<>();
	private final Set<NpcModelPreview> recentPreviews = new LinkedHashSet<>();
	private final ChangeListener previewScroll = e -> queuePreviewUpdate();
	private boolean previewUpdateQueued;
	private final Map<String, TagRow> visibleRows = new HashMap<>();
	private final Map<String, GroupHeader> visibleGroups = new HashMap<>();
	private boolean paused;
	private boolean needsRender;
	private NameOutlines.Rule copiedAppearance;
	private String spawnEditor;
	private Runnable tagSpawn;
	private boolean previewsEnabled = true;
	private volatile IdRequest choosingIdsFor;
	private List<Row> displayedRows = List.of();
	private Map<String, TagGroup> groups = Map.of();
	private Map<HighlightColor, Color> defaultColors = Map.of();
	private BorderWidths borderWidths = BorderWidths.DEFAULTS;
	private final NpcSearchField query;
	private final JButton add = new JButton("Add");
	private final JButton newGroup = new JButton("New group");
	private final JButton importTags = new JButton("Import…");
	private SwingWorker<HighlightImport, Void> importWorker;
	private boolean importing;
	private final JButton exportAll = new JButton("Export all");
	private final JTextArea feedback = new JTextArea(2, 1);
	private final JScrollPane feedbackPane = new JScrollPane(feedback);
	private long displayedProfile;
	private boolean lookupPending;
	private Row editing;
	private HighlightColor editingChannel;
	private ColorJButton editingSwatch;
	private RuneliteColorPicker picker;

	HighlightsPanel(AnotherNpcIndicatorPlugin plugin, ColorPickerManager colorPickers, HighlightShare sharing)
	{
		this.plugin = plugin;
		this.colorPickers = colorPickers;
		this.sharing = sharing;
		query = new NpcSearchField(() -> plugin.requestNpcNames(this, displayedProfile));
		setLayout(new BorderLayout());
		setBorder(new EmptyBorder(4, 8, 8, 8));
		JLabel title = new JLabel("Another NPC Indicator");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		JPanel heading = new JPanel(new BorderLayout(0, 8));
		heading.setOpaque(false);
		heading.add(title, BorderLayout.NORTH);
		JPanel form = new JPanel(new BorderLayout(4, 3));
		form.setOpaque(false);
		JLabel prompt = new JLabel("NPC name or ID");
		prompt.setLabelFor(query);
		form.add(prompt, BorderLayout.NORTH);
		form.add(query, BorderLayout.CENTER);
		form.add(add, BorderLayout.EAST);
		add.setEnabled(false);
		add.addActionListener(e -> submit());
		query.addActionListener(e -> submit());
		heading.add(form, BorderLayout.CENTER);
		feedback.setEditable(false);
		feedback.setLineWrap(true);
		feedback.setWrapStyleWord(true);
		feedback.setBackground(ColorScheme.DARK_GRAY_COLOR);
		feedback.getAccessibleContext().setAccessibleName("NPC lookup result");
		feedbackPane.setVisible(false);
		JPanel shareActions = new JPanel(new GridLayout(1, 2, 4, 0));
		shareActions.setOpaque(false);
		importTags.setEnabled(false);
		exportAll.setEnabled(false);
		importTags.addActionListener(e ->
		{
			long profile = displayedProfile;
			JPopupMenu menu = new JPopupMenu();
			menu.add("Paste shared highlights…").addActionListener(action -> pasteImport(profile));
			for (PluginHighlights.Source source : PluginHighlights.Source.values())
			{
				menu.add(source.label).addActionListener(action ->
				{
					showFeedback("Reading " + source.label + " highlights…");
					plugin.importFromPlugin(this, profile, source);
				});
			}
			menu.show(importTags, 0, importTags.getHeight());
		});
		exportAll.addActionListener(e -> export(null, null));
		shareActions.add(importTags);
		shareActions.add(exportAll);
		JPanel footer = new JPanel(new BorderLayout(0, 4));
		footer.setOpaque(false);
		footer.add(feedbackPane, BorderLayout.NORTH);
		footer.add(shareActions, BorderLayout.SOUTH);
		heading.add(footer, BorderLayout.SOUTH);
		JPanel fixedHeader = new JPanel(new BorderLayout(0, 8));
		fixedHeader.setBorder(new EmptyBorder(10, 8, 2, 8));
		fixedHeader.setBackground(ColorScheme.DARK_GRAY_COLOR);
		fixedHeader.add(heading, BorderLayout.NORTH);
		fixedHeader.add(makeGroupControls(), BorderLayout.SOUTH);
		getScrollPane().setColumnHeaderView(fixedHeader);
		getScrollPane().getViewport().addChangeListener(previewScroll);
		rows.setOpaque(false);
		add(rows, BorderLayout.CENTER);
	}

	private JPanel makeGroupControls()
	{
		JPanel controls = new JPanel(new BorderLayout(0, 3));
		controls.setOpaque(false);
		controls.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, SECTION_DIVIDER_COLOR),
			new EmptyBorder(7, 0, 0, 0)));
		JPanel actions = new JPanel(new BorderLayout(4, 0));
		actions.setOpaque(false);
		actions.add(filterLabel, BorderLayout.CENTER);
		newGroup.setMargin(new Insets(2, 5, 2, 5));
		newGroup.setEnabled(false);
		newGroup.addActionListener(e -> promptGroupName(displayedProfile, null));
		actions.add(newGroup, BorderLayout.EAST);
		controls.add(actions, BorderLayout.NORTH);

		filterRow.setOpaque(false);
		filterField.setToolTipText("Search saved NPC names, IDs, or groups");
		filterField.getAccessibleContext().setAccessibleName(filterLabel.getText());
		filterRow.add(filterField, BorderLayout.CENTER);
		clearFilter.setMargin(new Insets(0, 5, 0, 5));
		clearFilter.setEnabled(false);
		clearFilter.setToolTipText("Clear filter");
		clearFilter.getAccessibleContext().setAccessibleName("Clear filter");
		clearFilter.addActionListener(e -> resetFilter());
		filterRow.add(clearFilter, BorderLayout.EAST);
		controls.add(filterRow, BorderLayout.CENTER);
		filterField.getDocument().addDocumentListener(new DocumentListener()
		{
			public void insertUpdate(DocumentEvent event) { queueFilter(); }
			public void removeUpdate(DocumentEvent event) { queueFilter(); }
			public void changedUpdate(DocumentEvent event) { queueFilter(); }
		});
		return controls;
	}

	private void resetFilter()
	{
		filterField.setText("");
		filterField.requestFocusInWindow();
	}

	private void queueFilter()
	{
		if (filterQueued) return;
		filterQueued = true;
		// Replacing a selection in a text field can send a removal and an insertion together.
		SwingUtilities.invokeLater(() ->
		{
			filterQueued = false;
			applyFilter();
		});
	}

	private void applyFilter()
	{
		HighlightFilter next = new HighlightFilter(filterField.getText());
		clearFilter.setEnabled(!filterField.getText().isEmpty());
		if (next.text.equals(filter.text)) return;
		if (filter.text.isEmpty())
		{
			unfilteredScroll = getScrollPane().getVerticalScrollBar().getValue();
			view = unfilteredView.forSearch();
		}
		filter = next;
		if (filter.text.isEmpty())
		{
			view = unfilteredView;
			filterNames.clear();
		}
		else
		{
			view.collapsedGroups.clear();
		}
		renderRows();
		scrollAfterLayout(next, filter.text.isEmpty() ? unfilteredScroll : 0);
	}

	private void scrollAfterLayout(HighlightFilter expected, int position)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (filter == expected)
			{
				getScrollPane().validate();
				getScrollPane().getVerticalScrollBar().setValue(position);
			}
		});
	}

	private boolean requestFilterNames()
	{
		Set<Integer> needed = new HashSet<>();
		for (Row row : displayedRows)
		{
			if (filter.id != null && row.rule.byName() && row.rule.includedIds() == null)
				needed.add(filter.id);
			else if (filter.id == null && row.definitionId != null && row.rule.npcName.isEmpty())
				needed.add(row.definitionId);
		}
		needed.removeAll(filterNames.keySet());
		if (needed.isEmpty()) return false;
		ViewState searchView = view;
		needed.removeAll(searchView.pendingNames);
		if (needed.isEmpty()) return true;
		searchView.pendingNames.addAll(needed);
		plugin.resolveFilterNames(this, displayedProfile, needed, names ->
		{
			if (view == searchView)
			{
				searchView.pendingNames.removeAll(needed);
				filterNames.putAll(names);
				renderRows();
			}
		});
		return true;
	}

	private void submit()
	{
		if (!add.isEnabled())
		{
			return;
		}
		query.acceptSelection();
		if (query.getText().isBlank())
		{
			finishLookup(displayedProfile, "Enter an NPC name or ID.", false);
			return;
		}
		lookupPending = true;
		add.setEnabled(false);
		query.setEnabled(false);
		showFeedback("Looking up NPC…");
		plugin.addFromSidebar(this, displayedProfile, query.getText());
	}

	void showNpcNames(long profile, List<String> names)
	{
		if (profile == displayedProfile) query.namesLoaded(names);
	}

	void finishLookup(long profile, String result, boolean suggest)
	{
		if (displayedProfile == profile)
		{
			lookupPending = false;
			query.setEnabled(true);
			add.setEnabled(true);
			showFeedback(result);
			// Enter may have arrived while the directory was still being indexed.
			if (suggest && isShowing()) query.requestFocusInWindow();
		}
	}

	private void showFeedback(String text)
	{
		feedback.setText(text);
		feedback.setCaretPosition(0);
		feedbackPane.setVisible(!text.isEmpty());
		getScrollPane().revalidate();
	}

	void showFeedback(long profile, String message)
	{
		if (profile == displayedProfile)
		{
			showFeedback(message);
		}
	}

	void setPreviewsEnabled(boolean enabled)
	{
		if (previewsEnabled == enabled) return;
		previewsEnabled = enabled;
		if (!enabled) releasePreviews();
		if (paused) needsRender = true;
		else for (Row row : displayedRows)
		{
			if (view.expanded.contains(row.key())) refreshRow(row);
		}
	}

	void showRules(long profile, List<Row> newRows, Map<HighlightColor, Color> defaults, Map<String, TagGroup> groups,
		BorderWidths borderWidths)
	{
		Set<String> keys = newRows.stream().map(Row::key).collect(Collectors.toSet());
		if (picker != null && (displayedProfile != profile || !keys.contains(editing.key())))
		{
			closePicker();
		}
		if (displayedProfile != profile)
		{
			cancelImportPreview();
			importing = false;
			largeGroups.clear();
			copiedAppearance = null;
			spawnEditor = null;
			tagSpawn = null;
			releaseEditors();
			unfilteredView = new ViewState();
			view = unfilteredView;
			filter = new HighlightFilter("");
			filterNames.clear();
			filterField.setText("");
			clearFilter.setEnabled(false);
			scrollAfterLayout(filter, 0);
			lookupPending = false;
			query.resetSearch();
			query.setEnabled(true);
			showFeedback("");
		}
		boolean sameLayout = !paused && !needsRender && profile == displayedProfile && sameLayout(newRows, groups);
		List<Row> previous = displayedRows;
		Map<String, TagGroup> previousGroups = this.groups;
		boolean defaultsChanged = !this.defaultColors.equals(defaults) || !this.borderWidths.sameAs(borderWidths);
		displayedProfile = profile;
		displayedRows = List.copyOf(newRows);
		this.groups = groups;
		defaultColors = defaults;
		this.borderWidths = borderWidths;
		unfilteredView.retain(keys, groups.keySet());
		if (view != unfilteredView) view.retain(keys, groups.keySet());
		add.setEnabled(!lookupPending);
		newGroup.setEnabled(true);
		importTags.setEnabled(!importing);
		if (!sameLayout)
		{
			// Collapse once when a group first grows large, while respecting subsequent manual expansion.
			Map<String, Long> counts = displayedRows.stream().collect(Collectors.groupingBy(
				row -> TagGroup.forRule(groups, row.rule).id, Collectors.counting()));
			largeGroups.removeIf(id -> counts.getOrDefault(id, 0L) < LARGE_GROUP);
			counts.forEach((id, count) ->
			{
				if (count >= LARGE_GROUP && largeGroups.add(id)) unfilteredView.collapsedGroups.add(id);
			});
			renderRows();
			return;
		}

		for (TagGroup group : groups.values())
		{
			GroupHeader header = visibleGroups.get(group.id);
			if (header != null && group.visible != previousGroups.get(group.id).visible)
			{
				updateGroupHeader(header, profile, group);
			}
		}
		for (int i = 0; i < newRows.size(); i++)
		{
			Row next = newRows.get(i);
			if (!visibleRows.containsKey(next.key())) continue;
			NameOutlines.Rule old = previous.get(i).rule;
			boolean groupChanged = TagGroup.forRule(previousGroups, old).visible != TagGroup.forRule(groups, next.rule).visible;
			if (groupChanged || !old.sameSettings(next.rule) || !Objects.equals(old.previewId, next.rule.previewId)
				|| (defaultsChanged && view.expanded.contains(next.key())))
			{
				refreshRow(next);
			}
		}
		if (picker != null) editingSwatch.setColor(picker.getSelectedColor());
	}

	private boolean sameLayout(List<Row> next, Map<String, TagGroup> nextGroups)
	{
		if (next.isEmpty() || next.size() != displayedRows.size() || groups.size() != nextGroups.size()) return false;
		Iterator<TagGroup> current = groups.values().iterator();
		for (TagGroup group : nextGroups.values())
		{
			TagGroup old = current.next();
			if (!old.id.equals(group.id) || !old.name.equals(group.name)) return false;
		}
		for (int i = 0; i < next.size(); i++)
		{
			NameOutlines.Rule old = displayedRows.get(i).rule;
			NameOutlines.Rule rule = next.get(i).rule;
			if (!old.name.equals(rule.name) || !old.groupId.equals(rule.groupId) || !old.npcName.equals(rule.npcName)
				|| (!filter.text.isEmpty() && !Objects.equals(old.includedIds(), rule.includedIds()))) return false;
		}
		return true;
	}

	private void renderRows()
	{
		needsRender = paused;
		if (paused) return;
		rows.removeAll();
		visibleRows.clear();
		visibleGroups.clear();
		long profile = displayedProfile;
		ReorderList sections = new ReorderList(8, order -> plugin.reorderGroups(profile, order));
		rows.add(sections, BorderLayout.CENTER);
		boolean searching = !filter.text.isEmpty();
		boolean emptyLibrary = displayedRows.isEmpty() && groups.values().stream().allMatch(g -> TagGroup.UNGROUPED.id.equals(g.id));
		boolean showFilter = searching || !emptyLibrary;
		filterRow.setVisible(showFilter);
		filterLabel.setText(showFilter ? "Filter highlights" : "Groups");
		filterLabel.setLabelFor(showFilter ? filterField : null);
		exportAll.setEnabled(!emptyLibrary);
		boolean resolvingNames = searching && requestFilterNames();
		if (!searching && displayedRows.isEmpty())
		{
			sections.add(emptyState("No highlights yet",
				"Shift-right-click an NPC.<br>Choose <b>Tag (ANI)</b> for its ID<br>or <b>Tag-all (ANI)</b> for all NPCs<br>with that name.<br><br>"
					+ "You can also search by name<br>or ID above, or use <b>Import…</b>."));
		}
		Map<String, List<Row>> members = displayedRows.stream()
			.collect(Collectors.groupingBy(row -> TagGroup.forRule(groups, row.rule).id));
		for (TagGroup group : groups.values())
		{
			// Keep a hidden Ungrouped header accessible so players can turn new highlights back on.
			if (emptyLibrary && group.visible) continue;
			List<Row> groupRows = members.getOrDefault(group.id, List.of());
			if (searching && !filter.containsText(group.name))
			{
				groupRows = groupRows.stream().filter(row -> filter.matches(row, filterNames)).collect(Collectors.toList());
				if (groupRows.isEmpty()) continue;
			}
			JPanel section = new JPanel(new BorderLayout());
			section.setOpaque(false);
			GroupHeader header = new GroupHeader(groupRows.size());
			visibleGroups.put(group.id, header);
			updateGroupHeader(header, profile, group);
			section.add(header, BorderLayout.NORTH);
			sections.addItem(group.id, section, header, "group " + group.name);
			if (view.collapsedGroups.contains(group.id)) continue;
			if (groupRows.isEmpty())
			{
				JLabel hint = new JLabel(TagGroup.UNGROUPED.id.equals(group.id)
					? "New tags appear here." : "<html>Choose this group in<br>an NPC’s tag editor.</html>");
				hint.setForeground(Color.LIGHT_GRAY);
				hint.setBorder(BorderFactory.createCompoundBorder(GROUP_GUIDE, new EmptyBorder(3, 6, 5, 0)));
				section.add(hint, BorderLayout.CENTER);
				continue;
			}
			ReorderList tags = new ReorderList(4, order -> plugin.reorderTags(profile, group.id, order));
			tags.setBorder(GROUP_GUIDE);
			tags.getAccessibleContext().setAccessibleName("Highlights in " + group.name);
			int limit = view.rowLimits.getOrDefault(group.id, LARGE_GROUP);
			int shown = Math.min(limit, groupRows.size());
			for (Row row : groupRows.subList(0, shown))
			{
				TagRow item = new TagRow();
				visibleRows.put(row.key(), item);
				updateRow(item, profile, row);
				tags.addItem(row.key(), item, item.header, row.rule.label() + " within " + group.name);
			}
			section.add(tags, BorderLayout.CENTER);
			if (shown < groupRows.size())
			{
				int more = Math.min(LARGE_GROUP, groupRows.size() - shown);
				JButton next = new JButton("Show " + more + " more (" + shown + " of " + groupRows.size() + ")");
				next.addActionListener(e ->
				{
					view.rowLimits.put(group.id, shown + more);
					renderRows();
				});
				section.add(next, BorderLayout.SOUTH);
			}
		}
		if (searching && sections.getComponentCount() == 0)
		{
			PluginErrorPanel empty = resolvingNames
				? emptyState("Searching highlights…", "Looking up NPC names and IDs.")
				: emptyState("No matching highlights", "Try another NPC name,<br>ID or group.");
			JButton clear = new JButton("Clear filter");
			clear.addActionListener(e -> resetFilter());
			JPanel action = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 8));
			action.setOpaque(false);
			action.add(clear);
			empty.add(action, BorderLayout.SOUTH);
			sections.add(empty);
		}
		previews.values().removeIf(preview ->
		{
			if (SwingUtilities.isDescendingFrom(preview, rows)) return false;
			preview.release();
			return true;
		});
		if (choosingIdsFor != null && (!view.expanded.contains(choosingIdsFor.name) || !visibleRows.containsKey(choosingIdsFor.name)))
		{
			choosingIdsFor = null;
		}
		revalidate();
		repaint();
		queuePreviewUpdate();
	}

	private static PluginErrorPanel emptyState(String title, String instructions)
	{
		PluginErrorPanel empty = new PluginErrorPanel();
		empty.setBorder(new EmptyBorder(16, 4, 10, 4));
		empty.setContent(title, instructions);
		return empty;
	}

	@Override
	public void onActivate()
	{
		paused = false;
		if (needsRender) renderRows();
	}

	void pauseUpdates()
	{
		paused = true;
		if (!previews.isEmpty())
		{
			releasePreviews();
			needsRender = true;
		}
	}

	@Override
	public void onDeactivate()
	{
		pauseUpdates();
		query.dismiss();
		plugin.editorClosed(this);
	}

	private JScrollPane dialogAnchor()
	{
		// Swing centers dialogs on their parent. The full tag list can extend far beyond the visible sidebar.
		return getScrollPane();
	}

	void editMatches(long profile, List<String> matches, Runnable markSpawn)
	{
		if (profile != displayedProfile) return;
		Map<String, Row> choices = new LinkedHashMap<>();
		for (String key : matches)
		{
			displayedRows.stream().filter(row -> row.key().equals(key)).findFirst().ifPresent(row ->
				choices.put(row.filterLabel(filterNames) + "  ·  " + TagGroup.forRule(groups, row.rule).name, row));
		}
		if (choices.isEmpty()) return;
		String choice = choices.keySet().iterator().next();
		if (choices.size() > 1)
		{
			choice = (String) JOptionPane.showInputDialog(dialogAnchor(), "Which saved tag do you want to edit?",
				"Matching tags", JOptionPane.PLAIN_MESSAGE, null, choices.keySet().toArray(), choice);
		}
		Row selected = choices.get(choice);
		if (selected == null || profile != displayedProfile) return;
		// The chooser is modal, but profile and rule updates can still arrive on the EDT.
		Row target = displayedRows.stream().filter(row -> row.key().equals(selected.key())).findFirst().orElse(null);
		if (target == null) return;
		TagGroup group = TagGroup.forRule(groups, target.rule);
		if (!filter.text.isEmpty() && !filter.containsText(group.name) && !filter.matches(target, filterNames))
		{
			filterField.setText("");
			applyFilter();
		}
		spawnEditor = target.key();
		tagSpawn = markSpawn;
		view.collapsedGroups.remove(group.id);
		view.expanded.add(target.key());
		if (largeGroups.contains(group.id))
		{
			int position = 0;
			for (Row row : displayedRows)
			{
				if (TagGroup.forRule(groups, row.rule).id.equals(group.id)) position++;
				if (row.key().equals(target.key())) break;
			}
			view.rowLimits.merge(group.id, Math.max(position, LARGE_GROUP), Math::max);
		}
		// Edit tag can be requested before RuneLite delivers the panel activation callback.
		paused = false;
		renderRows();
		SwingUtilities.invokeLater(() ->
		{
			TagRow item = visibleRows.get(target.key());
			if (profile == displayedProfile && item != null)
			{
				JButton header = item.header.disclosure;
				getScrollPane().validate();
				header.scrollRectToVisible(new Rectangle(0, 0, header.getWidth(),
					Math.max(header.getHeight(), getScrollPane().getViewport().getExtentSize().height)));
				header.requestFocusInWindow();
			}
		});
	}

	// Keep the drag handle and its list position when refreshing just one row.
	private static class Header extends JPanel
	{
		final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		JButton disclosure;

		Header()
		{
			super(new BorderLayout(4, 0));
			actions.setOpaque(false);
			add(actions, BorderLayout.EAST);
		}

		void reset(JButton button)
		{
			if (disclosure != null) remove(disclosure);
			disclosure = button;
			add(button, BorderLayout.CENTER);
			actions.removeAll();
		}
	}

	private static final class GroupHeader extends Header
	{
		final int count;

		GroupHeader(int count)
		{
			this.count = count;
			setBorder(ROW_PADDING);
			setBackground(ROW_BACKGROUND);
		}
	}

	private void updateGroupHeader(GroupHeader header, long profile, TagGroup group)
	{
		boolean open = !view.collapsedGroups.contains(group.id);
		JButton name = disclosureButton(group.name + " (" + header.count + ")", open, group.visible, "group " + group.name);
		name.setFont(FontManager.getRunescapeBoldFont());
		name.addActionListener(e ->
		{
			if (!view.collapsedGroups.remove(group.id))
			{
				view.collapsedGroups.add(group.id);
			}
			renderRows();
		});
		header.reset(name);
		JButton eye = eyeButton(group.visible, "group " + group.name);
		eye.addActionListener(e -> plugin.setGroupVisible(profile, group.id, !group.visible));
		header.actions.add(eye);
		JButton more = new JButton("⋯");
		more.setMargin(new Insets(1, 4, 1, 4));
		more.setToolTipText("Manage group " + group.name);
		more.getAccessibleContext().setAccessibleName(more.getToolTipText());
		more.addActionListener(e -> groupMenu(profile, group).show(more, 0, more.getHeight()));
		header.actions.add(more);
		header.revalidate();
		header.repaint();
	}

	JPopupMenu groupMenu(long profile, TagGroup group)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add("Export group").addActionListener(e -> export(group, null));
		if (TagGroup.UNGROUPED.id.equals(group.id)) return menu;
		menu.add("Rename group").addActionListener(e -> promptGroupName(profile, group));
		menu.addSeparator();
		menu.add("Remove group, keep tags…").addActionListener(e ->
		{
			if (confirm("Remove group", "Move the tags in “" + group.name + "” to Ungrouped?", "Remove group"))
			{
				plugin.removeGroup(profile, group.id);
			}
		});
		menu.add("Delete group and tags…").addActionListener(e ->
		{
			if (profile != displayedProfile) return;
			// Search results can show a subset. Confirm the entire saved membership.
			Set<String> members = displayedRows.stream().filter(row -> group.id.equals(row.rule.groupId))
				.map(Row::key).collect(Collectors.toUnmodifiableSet());
			String count = members.size() == 1 ? "1 tag" : members.size() + " tags";
			if (confirm("Delete group and tags", "Permanently delete “" + group.name + "” and " + count
				+ " in this group?", "Delete group and tags"))
			{
				plugin.deleteGroup(profile, group, members);
			}
		});
		return menu;
	}

	private boolean confirm(String title, String question, String action)
	{
		return JOptionPane.showOptionDialog(dialogAnchor(), question, title, JOptionPane.DEFAULT_OPTION,
			JOptionPane.WARNING_MESSAGE, null, new String[]{action, "Cancel"}, "Cancel") == 0;
	}

	private void deleteTag(long profile, Row target)
	{
		if (profile == displayedProfile && confirm("Delete tag", "Delete the saved tag for “"
			+ target.filterLabel(filterNames) + "”?", "Delete tag"))
		{
			plugin.remove(profile, target.key());
		}
	}

	private void promptGroupName(long profile, TagGroup group)
	{
		String name = (String) JOptionPane.showInputDialog(group == null ? newGroup : dialogAnchor(),
			"Group name", group == null ? "New group" : "Rename group", JOptionPane.PLAIN_MESSAGE,
			null, null, group == null ? "" : group.name);
		if (name != null && displayedProfile == profile)
		{
			showFeedback("");
			plugin.nameGroup(profile, group == null ? null : group.id, name);
		}
	}

	private void export(TagGroup group, Row single)
	{
		String json = encodeSelection(group, single);
		try
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
			showFeedback(single != null ? "Copied NPC settings." : group != null ? "Copied group: " + group.name : "Copied all saved highlights.");
		}
		catch (IllegalStateException | SecurityException unavailable)
		{
			JTextArea output = shareText(json);
			output.setEditable(false);
			output.selectAll();
			JOptionPane.showMessageDialog(dialogAnchor(), new JScrollPane(output), "Copy highlight export", JOptionPane.PLAIN_MESSAGE);
		}
	}

	String encodeSelection(TagGroup group, Row single)
	{
		List<NameOutlines.Rule> selected = single == null ? displayedRows.stream()
			.filter(row -> group == null || TagGroup.forRule(groups, row.rule).id.equals(group.id))
			.map(row -> row.rule).collect(Collectors.toList()) : List.of(single.rule);
		return sharing.encode(selected, group == null ? groups : Map.of(group.id, group), defaultColors);
	}

	private static JTextArea shareText(String value)
	{
		JTextArea text = new JTextArea(value, 8, 42);
		text.setLineWrap(true);
		return text;
	}

	private void pasteImport(long profile)
	{
		JTextArea input = shareText("");
		int result = JOptionPane.showOptionDialog(importTags, new JScrollPane(input), "Paste Another NPC Indicator export",
			JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, new String[]{"Preview", "Cancel"}, "Preview");
		if (result == 0 && displayedProfile == profile)
		{
			String text = input.getText();
			plugin.previewImport(this, profile, () -> sharing.decode(text));
		}
	}

	void importStatus(long profile, boolean busy, String message)
	{
		if (displayedProfile != profile) return;
		importing = busy;
		importTags.setEnabled(!busy);
		showFeedback(message);
	}

	private void cancelImportPreview()
	{
		if (importWorker != null) importWorker.cancel(false);
		importWorker = null;
	}

	void prepareImport(long profile, long revision, Supplier<HighlightImport> prepare)
	{
		if (displayedProfile != profile) return;
		cancelImportPreview();
		importStatus(profile, true, "Preparing import preview…");
		importWorker = new SwingWorker<HighlightImport, Void>()
		{
			@Override
			protected HighlightImport doInBackground()
			{
				return prepare.get();
			}

			@Override
			protected void done()
			{
				if (importWorker != this || isCancelled() || displayedProfile != profile) return;
				importWorker = null;
				importStatus(profile, false, "");
				try
				{
					HighlightImport.Selection selection = ImportDialog.review(dialogAnchor(), get());
					if (selection != null) plugin.applyImport(HighlightsPanel.this, profile, revision, selection);
				}
				catch (ExecutionException ex)
				{
					showFeedback("Import stopped. " + (ex.getCause() instanceof IllegalArgumentException
						? ex.getCause().getMessage() : "Could not read the highlights."));
				}
				catch (InterruptedException ex)
				{
					showFeedback("Import was interrupted. Try again.");
				}
			}
		};
		importWorker.execute();
	}

	private static JButton eyeButton(boolean visible, String target)
	{
		JButton eye = new JButton(visible ? VISIBLE : HIDDEN);
		eye.setMargin(new Insets(2, 5, 2, 5));
		eye.setBorderPainted(false);
		eye.setContentAreaFilled(false);
		eye.setToolTipText((visible ? "Hide " : "Show ") + target);
		eye.getAccessibleContext().setAccessibleName(eye.getToolTipText());
		return eye;
	}

	private static JButton disclosureButton(String label, boolean open, boolean visible, String target)
	{
		JButton disclosure = new JButton((open ? "▾" : "▸") + (label.isEmpty() ? "" : "  " + label));
		disclosure.setMargin(new Insets(2, 0, 2, 0));
		disclosure.setHorizontalAlignment(SwingConstants.LEFT);
		disclosure.setBorderPainted(false);
		disclosure.setContentAreaFilled(false);
		disclosure.setMinimumSize(new Dimension(20, 22));
		disclosure.setForeground(visible ? Color.WHITE : Color.LIGHT_GRAY);
		disclosure.setToolTipText((open ? "Collapse " : "Expand ") + target);
		disclosure.getAccessibleContext().setAccessibleName(disclosure.getToolTipText());
		return disclosure;
	}

	private static final class TagRow extends JPanel
	{
		final Header header = new Header();
		JPanel editor;

		TagRow()
		{
			super(new BorderLayout(0, 5));
			setBorder(ROW_PADDING);
			setBackground(ROW_BACKGROUND);
			header.setOpaque(false);
			add(header, BorderLayout.NORTH);
		}
	}

	private void refreshRow(Row target)
	{
		if (paused)
		{
			needsRender = true;
			return;
		}
		TagRow row = visibleRows.get(target.key());
		if (row == null) return;
		if (!view.expanded.contains(target.key()))
		{
			NpcModelPreview preview = previews.remove(target.key());
			if (preview != null) preview.release();
			if (choosingIdsFor != null && choosingIdsFor.name.equals(target.key())) choosingIdsFor = null;
		}
		updateRow(row, displayedProfile, target);
		row.revalidate();
		row.repaint();
		queuePreviewUpdate();
	}

	private void updateRow(TagRow row, long profile, Row target)
	{
		NameOutlines.Rule rule = target.rule;
		String name = rule.label();
		boolean open = view.expanded.contains(target.key());
		if (row.editor != null)
		{
			row.remove(row.editor);
			row.editor = null;
		}
		TagGroup group = TagGroup.forRule(groups, rule);
		String label = filter.text.isEmpty() ? name : target.filterLabel(filterNames);
		JButton disclosure = disclosureButton(label, open, rule.visible && group.visible, label);
		disclosure.addActionListener(e ->
		{
			if (!view.expanded.remove(target.key()))
			{
				view.expanded.add(target.key());
			}
			refreshRow(target);
		});
		row.header.reset(disclosure);
		JButton visibility = eyeButton(rule.visible, "highlights for " + name);
		visibility.addActionListener(e -> plugin.setVisible(profile, rule.name, !rule.visible));
		row.header.actions.add(visibility);
		JButton more = new JButton("⋯");
		more.setMargin(new Insets(1, 4, 1, 4));
		more.setToolTipText("Manage tag for " + name);
		more.getAccessibleContext().setAccessibleName(more.getToolTipText());
		more.addActionListener(e -> appearanceMenu(profile, target).show(more, 0, more.getHeight()));
		row.header.actions.add(more);

		if (open)
		{
			JPanel settings = new JPanel(new DynamicGridLayout(0, 1, 0, 3));
			settings.setOpaque(false);
			if (previewsEnabled) settings.add(modelPreview(profile, rule, group.visible));
			if (rule.byName())
			{
				Set<Integer> ids = rule.includedIds();
				JButton editIds = new JButton("Highlight IDs · " + idSummary(ids));
				editIds.setToolTipText("Choose which IDs to highlight for " + name);
				editIds.addActionListener(e ->
				{
					if (choosingIdsFor != null && choosingIdsFor.name.equals(rule.name)) return;
					choosingIdsFor = new IdRequest(profile, rule);
					plugin.chooseHighlightIds(this, choosingIdsFor);
				});
				settings.add(editIds);
			}
			if (rule.individual != null)
			{
				IndividualTag spawn = rule.individual;
				settings.add(new JLabel("This NPC · ID " + spawn.definition + " · plane " + spawn.anchor.getPlane()));
			}
			JPanel assignment = new JPanel(new BorderLayout(5, 0));
			assignment.setOpaque(false);
			JLabel groupLabel = new JLabel("Group");
			JComboBox<TagGroup> choices = new JComboBox<>(groups.values().toArray(new TagGroup[0]));
			DefaultListCellRenderer groupRenderer = new DefaultListCellRenderer();
			groupRenderer.putClientProperty("html.disable", true);
			choices.setRenderer(groupRenderer);
			groupLabel.setLabelFor(choices);
			choices.setSelectedItem(group);
			choices.getAccessibleContext().setAccessibleName("Group for " + name);
			choices.addActionListener(e ->
			{
				TagGroup selected = (TagGroup) choices.getSelectedItem();
				if (selected != null && !selected.id.equals(group.id))
				{
					plugin.moveToGroup(profile, rule.name, selected.id);
				}
			});
			assignment.add(groupLabel, BorderLayout.WEST);
			assignment.add(choices, BorderLayout.CENTER);
			settings.add(assignment);
			for (HighlightStyle style : HighlightStyle.values())
			{
				settings.add(makeStyleRow(profile, target, style));
			}
			JButton export = new JButton("Export NPC");
			export.addActionListener(e -> export(group, target));
			settings.add(export);
			JButton remove = new JButton("Remove tag");
			remove.setToolTipText("Remove tag for " + name);
			remove.addActionListener(e -> deleteTag(profile, target));
			settings.add(remove);
			row.editor = settings;
			row.add(settings, BorderLayout.CENTER);
		}
	}

	private static String idSummary(Set<Integer> ids)
	{
		if (ids == null) return "All";
		if (ids.isEmpty()) return "None";
		return ids.size() == 1 ? "ID " + ids.iterator().next() : ids.size() + " selected";
	}

	JPopupMenu appearanceMenu(long profile, Row target)
	{
		JPopupMenu menu = new JPopupMenu();
		menu.add("Copy appearance").addActionListener(e ->
		{
			if (profile != displayedProfile) return;
			copiedAppearance = target.rule.copyAs(target.key());
			showFeedback("Copied appearance from " + target.rule.label() + ".");
		});
		JMenuItem paste = menu.add("Paste appearance");
		paste.setEnabled(copiedAppearance != null);
		paste.addActionListener(e ->
		{
			if (profile != displayedProfile || copiedAppearance == null) return;
			if (picker != null && editing.key().equals(target.key())) closePicker();
			plugin.pasteAppearance(profile, target.key(), copiedAppearance);
		});
		if (target.key().equals(spawnEditor) && tagSpawn != null)
		{
			menu.addSeparator();
			Runnable action = tagSpawn;
			menu.add("Tag this spawn separately").addActionListener(e -> action.run());
		}
		menu.addSeparator();
		menu.add("Delete tag…").addActionListener(e -> deleteTag(profile, target));
		return menu;
	}

	private JPanel makeStyleRow(long profile, Row target, HighlightStyle style)
	{
		NameOutlines.Rule rule = target.rule;
		JPanel section = new JPanel(new BorderLayout());
		section.setOpaque(false);
		JCheckBox enabled = new JCheckBox(style.label, rule.enabled.contains(style));
		enabled.setOpaque(false);
		enabled.addActionListener(e -> plugin.setStyleEnabled(profile, rule.name, style, enabled.isSelected()));
		section.add(enabled, BorderLayout.CENTER);
		EnumSet<HighlightStyle> openStyles = view.expandedStyles.computeIfAbsent(target.key(), key -> rule.enabled.clone());
		boolean open = openStyles.contains(style);
		JButton disclosure = disclosureButton("", open, true, style.label + " settings for " + rule.label());
		disclosure.setHorizontalAlignment(SwingConstants.CENTER);
		disclosure.setMargin(new Insets(0, 6, 0, 6));
		disclosure.addActionListener(e ->
		{
			if (open) openStyles.remove(style);
			else openStyles.add(style);
			refreshRow(target);
		});
		section.add(disclosure, BorderLayout.EAST);
		if (open)
		{
			JPanel options = new JPanel(new GridLayout(0, 1, 0, 2));
			options.setOpaque(false);
			options.setBorder(STYLE_GUIDE);
			for (HighlightColor channel : style.channels)
			{
				options.add(makeColorRow(profile, target, style, channel));
			}
			section.add(options, BorderLayout.SOUTH);
		}
		return section;
	}

	private JPanel makeColorRow(long profile, Row target, HighlightStyle style, HighlightColor channel)
	{
		NameOutlines.Rule rule = target.rule;
		String label = style.label + " " + channel.label.toLowerCase(Locale.ROOT);
		String name = rule.label();
		JPanel line = new JPanel(new BorderLayout(6, 0));
		line.setOpaque(false);
		line.setBorder(new EmptyBorder(0, 5, 0, 0));
		JLabel channelLabel = new JLabel(channel.label);
		channelLabel.setPreferredSize(colorLabelSize);
		line.add(channelLabel, BorderLayout.WEST);
		ColorJButton swatch = new ColorJButton("", rule.color(channel, defaultColors));
		swatch.setPreferredSize(new Dimension(36, 18));
		swatch.setBorder(BorderFactory.createLineBorder(Color.GRAY));
		String swatchName = label + " color for " + name;
		swatch.getAccessibleContext().setAccessibleName(swatchName);
		swatch.setToolTipText(swatchName + " · Choose a color or reuse a recent color and its opacity");
		swatch.addActionListener(e -> editColor(profile, target, channel, label, swatch));
		if (isEditing(target, channel))
		{
			editingSwatch = swatch;
			swatch.setColor(picker.getSelectedColor());
		}
		JPanel preview = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		preview.setOpaque(false);
		preview.add(swatch);
		line.add(preview, BorderLayout.CENTER);
		boolean custom = rule.overrides.containsKey(channel);
		JButton reset = new JButton(custom ? "Reset" : "Default");
		reset.setMargin(new Insets(1, 4, 1, 4));
		reset.setEnabled(custom);
		reset.setToolTipText((custom ? "Use plugin default for " : "Using plugin default for ") + label);
		reset.addActionListener(e ->
		{
			if (isEditing(target, channel))
			{
				closePicker();
			}
			plugin.changeColor(profile, rule.name, channel, null, true);
		});
		line.add(reset, BorderLayout.EAST);
		return line;
	}

	private boolean isEditing(Row target, HighlightColor channel)
	{
		return picker != null && editing.key().equals(target.key()) && editingChannel == channel;
	}

	private void editColor(long profile, Row target, HighlightColor channel, String label, ColorJButton swatch)
	{
		Color initial = swatch.getColor();
		// RuneLite's last argument hides the alpha control when true.
		RuneliteColorPicker dialog = colorPickers.create(this, initial, target.rule.label() + " · " + label, false);
		picker = dialog;
		editing = target;
		editingChannel = channel;
		editingSwatch = swatch;
		dialog.setOnColorChange(color ->
		{
			// RuneLite can commit its hex field on focus loss after this dialog has closed.
			if (picker != dialog) return;
			editingSwatch.setColor(color);
			NpcModelPreview preview = previews.get(target.rule.name);
			if (preview != null) preview.pickerColor(channel, color);
			plugin.changeColor(profile, target.rule.name, channel, color, false);
		});
		dialog.setOnClose(color ->
		{
			if (picker != dialog) return;
			boolean changed = !color.equals(initial);
			plugin.changeColor(profile, target.rule.name, channel, changed ? color : null, changed);
			picker = null;
			editing = null;
			editingSwatch = null;
			// Creating the next picker closes this one synchronously. Keep its anchor attached until then.
			SwingUtilities.invokeLater(() ->
			{
				if (displayedProfile == profile && picker == null)
				{
					displayedRows.stream().filter(row -> row.key().equals(target.key())).findFirst().ifPresent(this::refreshRow);
				}
			});
		});
		dialog.setLocationRelativeTo(swatch);
		dialog.setVisible(true);
	}

	void closePicker()
	{
		if (picker != null)
		{
			plugin.changeColor(displayedProfile, editing.rule.name, editingChannel, null, false);
			NpcModelPreview preview = previews.get(editing.rule.name);
			if (preview != null) preview.pickerColor(editingChannel, null);
			picker.setOnClose(null);
			picker.setOnColorChange(null);
			picker.dispatchEvent(new WindowEvent(picker, WindowEvent.WINDOW_CLOSING));
			picker = null;
			editing = null;
			editingSwatch = null;
		}
	}

	private NpcModelPreview modelPreview(long profile, NameOutlines.Rule rule, boolean groupVisible)
	{
		NpcModelPreview preview = previews.get(rule.name);
		if (preview == null || !Objects.equals(preview.preferredId, rule.previewId) || !preview.hasScope(rule.includedIds()))
		{
			if (preview != null) preview.release();
			preview = new NpcModelPreview(rule.previewId, id -> plugin.setPreviewVariant(profile, rule.name, id),
				() -> requestPreview(profile, rule.name));
			previews.put(rule.name, preview);
		}
		preview.settings(rule, defaultColors, borderWidths, groupVisible);
		if (picker != null && editing.key().equals(rule.name))
		{
			preview.pickerColor(editingChannel, picker.getSelectedColor());
		}
		return preview;
	}

	private void requestPreview(long profile, String name)
	{
		NpcModelPreview preview = previews.get(name);
		if (preview != null) plugin.requestModel(this, profile, name, preview);
	}

	private void queuePreviewUpdate()
	{
		if (paused || previewUpdateQueued || (previews.isEmpty() && recentPreviews.isEmpty())) return;
		// Let Swing finish laying out the rows and coalesce scroll and resize notifications.
		previewUpdateQueued = true;
		SwingUtilities.invokeLater(() ->
		{
			previewUpdateQueued = false;
			updateVisiblePreviews();
		});
	}

	void updateVisiblePreviews()
	{
		if (paused) return;
		// A replacement model can have the same preferred height without a viewport resize.
		if (!getScrollPane().isValid()) getScrollPane().validate();
		recentPreviews.removeIf(preview -> !preview.active());
		for (NpcModelPreview preview : previews.values())
		{
			boolean visible = !preview.getVisibleRect().isEmpty();
			preview.setInViewport(visible);
			if (visible) recentPreviews.remove(preview);
			else if (preview.hasScene()) recentPreviews.add(preview);
		}
		// Keep a few completed scenes for scrolling back without retaining every visited model.
		Iterator<NpcModelPreview> oldest = recentPreviews.iterator();
		while (recentPreviews.size() > OFFSCREEN_SCENES)
		{
			oldest.next().discardScene();
			oldest.remove();
		}
	}

	// ID lookup belongs to the open editor, even when the player has disabled model previews.
	static final class IdRequest
	{
		final long profile;
		final String name;
		final Set<Integer> original;

		IdRequest(long profile, NameOutlines.Rule rule)
		{
			this.profile = profile;
			name = rule.name;
			original = rule.includedIds();
		}
	}

	boolean isChoosingIds(IdRequest request)
	{
		return choosingIdsFor == request;
	}

	void reviewHighlightIds(IdRequest request, List<PreviewVariant> choices)
	{
		if (!isChoosingIds(request)) return;
		try
		{
			HighlightIdSelection draft = new HighlightIdSelection(request.original, choices);
			int action = JOptionPane.showOptionDialog(dialogAnchor(), draft, "Highlight IDs for " + request.name, JOptionPane.DEFAULT_OPTION,
				JOptionPane.PLAIN_MESSAGE, null, new String[]{"Apply", "Cancel"}, "Apply");
			if (action == 0 && isChoosingIds(request))
			{
				plugin.setHighlightIds(this, request.profile, request.name, request.original, draft.selection());
			}
		}
		finally
		{
			if (isChoosingIds(request)) choosingIdsFor = null;
		}
	}

	private void releaseEditors()
	{
		choosingIdsFor = null;
		releasePreviews();
	}

	private void releasePreviews()
	{
		previews.values().forEach(NpcModelPreview::release);
		previews.clear();
		recentPreviews.clear();
	}

	void shutDown()
	{
		getScrollPane().getViewport().removeChangeListener(previewScroll);
		cancelImportPreview();
		query.dismiss();
		closePicker();
		releaseEditors();
	}

	private static final class ViewState
	{
		final Set<String> expanded = new HashSet<>();
		final Set<Integer> pendingNames = new HashSet<>();
		final Map<String, EnumSet<HighlightStyle>> expandedStyles = new HashMap<>();
		final Set<String> collapsedGroups = new HashSet<>();
		final Map<String, Integer> rowLimits = new HashMap<>();

		ViewState forSearch()
		{
			ViewState copy = new ViewState();
			copy.expanded.addAll(expanded);
			expandedStyles.forEach((key, styles) -> copy.expandedStyles.put(key, styles.clone()));
			return copy;
		}

		void retain(Set<String> keys, Set<String> groupIds)
		{
			expanded.retainAll(keys);
			expandedStyles.keySet().retainAll(keys);
			collapsedGroups.retainAll(groupIds);
			rowLimits.keySet().retainAll(groupIds);
		}
	}

	static final class Row
	{
		final NameOutlines.Rule rule;
		final Integer definitionId;

		Row(NameOutlines.Rule rule)
		{
			this.rule = rule.copyAs(rule.name);
			if (rule.individual != null) definitionId = rule.individual.definition;
			else if (!rule.byName()) definitionId = HighlightFilter.parseId(rule.name.substring(1));
			else definitionId = null;
		}

		String filterLabel(Map<Integer, Set<String>> names)
		{
			if (rule.byName())
			{
				Set<Integer> ids = rule.includedIds();
				String scope = ids == null ? "All IDs" : ids.size() == 1 ? "Selected ID " + ids.iterator().next() : ids.size() + " selected IDs";
				return rule.label() + " · " + scope;
			}
			if (rule.npcName.isEmpty() && definitionId != null)
			{
				return names.getOrDefault(definitionId, Set.of()).stream().sorted().findFirst()
					.map(name -> name + " · " + rule.label()).orElse(rule.label());
			}
			return rule.label();
		}

		String key()
		{
			return rule.name;
		}
	}
}
