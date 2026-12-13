package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

final class ImportDialog extends JPanel
{
	private final HighlightImport plan;
	private final Set<String> checked = new HashSet<>();
	private final JCheckBox includeEmpty = new JCheckBox();
	private final JCheckBox differences = new JCheckBox("Differences only");
	private final JLabel summary = new JLabel();
	private final JLabel title = new JLabel();
	private final JLabel decision = new JLabel();
	private final ImportComparison comparison = new ImportComparison();
	private final JTable details = comparison.table();
	private final Choices choices = new Choices();
	private final JTable table;
	final JButton confirm = new JButton("Import selected");
	private HighlightImport.Selection selection;

	static HighlightImport.Selection review(Component parent, HighlightImport plan)
	{
		ImportDialog review = new ImportDialog(plan);
		JOptionPane pane = new JOptionPane(review, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
			null, new Object[]{review.confirm, "Cancel"}, "Cancel");
		review.confirm.addActionListener(event -> pane.setValue(review.confirm));
		JDialog dialog = pane.createDialog(parent, "Review highlight import");
		try
		{
			dialog.setResizable(true);
			dialog.setVisible(true);
			return pane.getValue() == review.confirm ? review.selection() : null;
		}
		finally
		{
			dialog.dispose();
		}
	}

	ImportDialog(HighlightImport plan)
	{
		super(new BorderLayout(0, 8));
		this.plan = plan;
		table = new JTable(choices);
		long conflicts = plan.entries.stream().filter(e -> e.status == HighlightImport.Status.CONFLICT).count();
		long added = plan.entries.stream().filter(e -> e.status == HighlightImport.Status.NEW).count();
		long identical = plan.entries.size() - conflicts - added;
		JPanel heading = new JPanel(new BorderLayout(6, 4));
		heading.add(new JLabel(added + " new   ·   " + conflicts + (conflicts == 1 ? " conflict" : " conflicts")
			+ "   ·   " + identical + " identical"), BorderLayout.CENTER);
		JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		JButton selectNew = new JButton("Select new");
		selectNew.setToolTipText("Select all new NPCs and keep your existing tags");
		selectNew.setEnabled(added > 0);
		selectNew.addActionListener(event -> selectNew());
		JButton clear = new JButton("Clear selection");
		clear.addActionListener(event ->
		{
			checked.clear();
			includeEmpty.setSelected(false);
			updateSelection();
		});
		actions.add(selectNew);
		actions.add(clear);
		heading.add(actions, BorderLayout.EAST);
		List<String> notes = new ArrayList<>(plan.notes);
		if (!plan.retainedVisibility.isEmpty())
		{
			notes.add("Keeping your group visibility for " + String.join(", ", plan.retainedVisibility) + ".");
		}
		if (!plan.emptyGroups.isEmpty())
		{
			notes.add("Empty groups include " + plan.emptyGroups.stream()
				.map(group -> group.name + (group.visible ? "" : " (hidden)")).collect(Collectors.joining(", ")) + ".");
		}
		if (!notes.isEmpty())
		{
			JTextArea text = new JTextArea(String.join("\n", notes), Math.min(3, notes.size() + 1), 42);
			text.setEditable(false);
			text.setLineWrap(true);
			text.setWrapStyleWord(true);
			text.setCaretPosition(0);
			heading.add(new JScrollPane(text), BorderLayout.SOUTH);
		}
		add(heading, BorderLayout.NORTH);

		if (plan.entries.isEmpty())
		{
			add(new JLabel("No NPC tags to import."), BorderLayout.CENTER);
		}
		else
		{
			JPanel body = new JPanel(new BorderLayout(0, 10));
			body.add(tagList(), BorderLayout.NORTH);
			body.add(comparisonPanel(), BorderLayout.CENTER);
			add(body, BorderLayout.CENTER);
			table.setRowSelectionInterval(0, 0);
		}

		JPanel footer = new JPanel(new BorderLayout(8, 0));
		footer.add(summary, BorderLayout.CENTER);
		if (!plan.emptyGroups.isEmpty())
		{
			includeEmpty.setText("Include empty groups (" + plan.emptyGroups.size() + ")");
			includeEmpty.setToolTipText("Include groups that were empty in the original export");
			includeEmpty.setSelected(true);
			includeEmpty.addActionListener(event -> updateSelection());
			footer.add(includeEmpty, BorderLayout.EAST);
		}
		add(footer, BorderLayout.SOUTH);
		selectNew();
	}

	private JScrollPane tagList()
	{
		table.getAccessibleContext().setAccessibleName("NPCs to import");
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.getTableHeader().setReorderingAllowed(false);
		table.setRowHeight(Math.max(24, table.getRowHeight()));
		table.setSelectionBackground(ColorScheme.MEDIUM_GRAY_COLOR);
		table.setSelectionForeground(Color.WHITE);
		table.setShowVerticalLines(false);
		table.setFillsViewportHeight(true);
		table.setPreferredScrollableViewportSize(new Dimension(610, Math.min(7, plan.entries.size()) * table.getRowHeight()));
		table.getColumnModel().getColumn(0).setMaxWidth(62);
		table.getColumnModel().getColumn(1).setPreferredWidth(235);
		table.getColumnModel().getColumn(2).setPreferredWidth(175);
		table.getColumnModel().getColumn(3).setPreferredWidth(125);
		TableCellRenderer checkbox = table.getDefaultRenderer(Boolean.class);
		table.setDefaultRenderer(Boolean.class, (list, value, selected, focus, row, col) ->
		{
			Component cell = checkbox.getTableCellRendererComponent(list, value, selected, focus, row, col);
			cell.setEnabled(choices.isCellEditable(row, col));
			return cell;
		});
		DefaultTableCellRenderer text = new DefaultTableCellRenderer()
		{
			@Override
			public Component getTableCellRendererComponent(JTable list, Object value, boolean selected, boolean focus, int row, int col)
			{
				super.getTableCellRendererComponent(list, value, selected, focus, row, col);
				HighlightImport.Entry entry = plan.entries.get(row);
				if (!selected)
				{
					boolean conflict = entry.status == HighlightImport.Status.CONFLICT;
					setForeground(entry.status == HighlightImport.Status.IDENTICAL ? Color.GRAY
						: col == 3 && conflict ? ColorScheme.BRAND_ORANGE : list.getForeground());
				}
				setToolTipText(list.getColumnName(col) + " · " + value);
				return this;
			}
		};
		text.putClientProperty("html.disable", true);
		table.setDefaultRenderer(String.class, text);
		table.getSelectionModel().addListSelectionListener(event ->
		{
			if (!event.getValueIsAdjusting()) updateComparison();
		});
		return new JScrollPane(table);
	}

	private JPanel comparisonPanel()
	{
		JPanel panel = new JPanel(new BorderLayout(0, 3));
		JPanel caption = new JPanel(new BorderLayout(8, 0));
		title.putClientProperty("html.disable", true);
		title.setForeground(Color.WHITE);
		title.setFont(FontManager.getRunescapeBoldFont());
		// Long NPC names can use the available space without widening the entire window.
		title.setPreferredSize(new Dimension(1, title.getFontMetrics(title.getFont()).getHeight()));
		caption.add(title, BorderLayout.CENTER);
		JPanel options = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
		options.add(decision);
		differences.setToolTipText("Compare changed settings without changing your import choices");
		differences.addActionListener(event -> updateComparison());
		options.add(differences);
		caption.add(options, BorderLayout.EAST);
		panel.add(caption, BorderLayout.NORTH);
		details.setPreferredScrollableViewportSize(new Dimension(610, details.getRowHeight() * 10));
		panel.add(new JScrollPane(details), BorderLayout.CENTER);
		return panel;
	}

	private void updateComparison()
	{
		int row = table.getSelectedRow();
		HighlightImport.Entry entry = row < 0 ? null : plan.entries.get(row);
		boolean conflict = entry != null && entry.status == HighlightImport.Status.CONFLICT;
		differences.setVisible(conflict);
		title.setText(entry == null ? "" : entry.incoming.label());
		title.setToolTipText(entry == null ? null : "NPC · " + entry.incoming.label());
		comparison.show(plan, entry, conflict && differences.isSelected());
		if (comparison.getRowCount() > 0) details.scrollRectToVisible(details.getCellRect(0, 0, true));
		updateDecision();
	}

	private void updateDecision()
	{
		int row = table.getSelectedRow();
		if (row < 0)
		{
			decision.setText("");
			return;
		}
		HighlightImport.Entry entry = plan.entries.get(row);
		boolean selected = checked.contains(entry.incoming.name);
		boolean conflict = entry.status == HighlightImport.Status.CONFLICT;
		decision.setForeground(conflict ? ColorScheme.BRAND_ORANGE : Color.LIGHT_GRAY);
		if (conflict) decision.setText(selected ? "Will replace your tag" : "Check Import to replace your tag");
		else if (entry.status == HighlightImport.Status.IDENTICAL) decision.setText("Already matches");
		else decision.setText(selected ? "Will add a new tag" : "Will skip this tag");
	}

	private void selectNew()
	{
		checked.clear();
		for (HighlightImport.Entry entry : plan.entries)
		{
			if (entry.status == HighlightImport.Status.NEW) checked.add(entry.incoming.name);
		}
		updateSelection();
	}

	private void updateSelection()
	{
		selection = plan.select(checked, includeEmpty.isSelected());
		confirm.setEnabled(!selection.isEmpty());
		summary.setText(selection.entries.size() + " selected   ·   " + selection.replacements + " to replace   ·   "
			+ selection.addedGroups + (selection.addedGroups == 1 ? " new group" : " new groups"));
		updateDecision();
		if (!plan.entries.isEmpty()) choices.fireTableRowsUpdated(0, plan.entries.size() - 1);
	}

	HighlightImport.Selection selection()
	{
		return selection;
	}

	private final class Choices extends AbstractTableModel
	{
		private final String[] columns = {"Import", "NPC", "Group", "Action"};

		@Override public int getRowCount() { return plan.entries.size(); }
		@Override public int getColumnCount() { return columns.length; }
		@Override public String getColumnName(int col) { return columns[col]; }
		@Override public Class<?> getColumnClass(int col) { return col == 0 ? Boolean.class : String.class; }

		@Override
		public boolean isCellEditable(int row, int col)
		{
			return col == 0 && plan.entries.get(row).status != HighlightImport.Status.IDENTICAL;
		}

		@Override
		public Object getValueAt(int row, int col)
		{
			HighlightImport.Entry entry = plan.entries.get(row);
			boolean selected = checked.contains(entry.incoming.name);
			switch (col)
			{
				case 0: return selected;
				case 1: return entry.incoming.label();
				case 2: return plan.groups.get(entry.incoming.groupId).name;
				default:
					switch (entry.status)
					{
						case NEW: return selected ? "Add" : "Skip";
						case IDENTICAL: return "Identical · skip";
						default: return selected ? "Replace mine" : "Keep mine";
					}
			}
		}

		@Override
		public void setValueAt(Object value, int row, int col)
		{
			if (!isCellEditable(row, col)) return;
			String name = plan.entries.get(row).incoming.name;
			if (Boolean.TRUE.equals(value)) checked.add(name);
			else checked.remove(name);
			updateSelection();
		}
	}
}
