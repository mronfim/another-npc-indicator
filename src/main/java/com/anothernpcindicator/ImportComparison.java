package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import net.runelite.client.ui.ColorScheme;

/** Compare the effective appearance, including any colors saved on disabled styles. */
final class ImportComparison extends AbstractTableModel
{
	private static final String[] COLUMNS = {"Setting", "Yours", "Incoming"};
	private final List<Line> lines = new ArrayList<>();
	private boolean comparing;

	JTable table()
	{
		JTable table = new JTable(this);
		table.getAccessibleContext().setAccessibleName("Highlight comparison");
		table.getTableHeader().setReorderingAllowed(false);
		table.setRowSelectionAllowed(false);
		table.setRowHeight(Math.max(23, table.getRowHeight()));
		table.setShowGrid(false);
		table.setFillsViewportHeight(true);
		table.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		table.setDefaultRenderer(Object.class, new Renderer());
		table.getColumnModel().getColumn(0).setPreferredWidth(158);
		table.getColumnModel().getColumn(1).setPreferredWidth(218);
		table.getColumnModel().getColumn(2).setPreferredWidth(218);
		return table;
	}

	void show(HighlightImport plan, HighlightImport.Entry entry, boolean differencesOnly)
	{
		lines.clear();
		if (entry != null)
		{
			NameOutlines.Rule mine = entry.existing;
			NameOutlines.Rule incoming = entry.incoming;
			comparing = mine != null;
			lines.add(new Line("Group", group(plan, mine), group(plan, incoming)));
			lines.add(new Line("Tag visibility", mine == null ? null : visibility(mine), visibility(incoming)));
			if (incoming.byName())
			{
				lines.add(new Line("Highlight IDs", mine == null ? null : ids(mine), ids(incoming)));
			}
			boolean filter = comparing && differencesOnly;
			if (filter) lines.removeIf(line -> !line.changed());
			for (HighlightStyle style : HighlightStyle.values())
			{
				if (!hasStyle(mine, style) && !hasStyle(incoming, style)) continue;
				Line heading = new Line(style.label, mine == null ? null : mode(mine, style), mode(incoming, style));
				int start = lines.size();
				for (HighlightColor channel : style.channels)
				{
					Color before = color(plan, mine, style, channel);
					Color after = color(plan, incoming, style, channel);
					if (before != null || after != null)
					{
						Line line = new Line(channel.label, before, after);
						line.inherited = before != null && !mine.overrides.containsKey(channel);
						if (!filter || line.changed()) lines.add(line);
					}
				}
				// Keep the style name above a changed swatch even when both tags have that style enabled.
				if (!filter || heading.changed() || lines.size() > start) lines.add(start, heading);
			}
		}
		fireTableDataChanged();
	}

	private static String group(HighlightImport plan, NameOutlines.Rule rule)
	{
		if (rule == null) return null;
		TagGroup group = TagGroup.forRule(plan.groups, rule);
		return group.name + (group.visible ? "" : " (hidden)");
	}

	private static String visibility(NameOutlines.Rule rule)
	{
		return rule.visible ? "Shown" : "Hidden";
	}

	private static String ids(NameOutlines.Rule rule)
	{
		Set<Integer> ids = rule.includedIds();
		if (ids == null) return "All matching IDs";
		return ids.isEmpty() ? "None" : ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
	}

	private static boolean hasStyle(NameOutlines.Rule rule, HighlightStyle style)
	{
		return rule != null && (rule.enabled.contains(style) || style.channels.stream().anyMatch(rule.overrides::containsKey));
	}

	private static String mode(NameOutlines.Rule rule, HighlightStyle style)
	{
		return rule.enabled.contains(style) ? "On" : "Off";
	}

	private static Color color(HighlightImport plan, NameOutlines.Rule rule, HighlightStyle style, HighlightColor channel)
	{
		if (rule == null) return null;
		return rule.enabled.contains(style) ? rule.color(channel, plan.defaults) : rule.overrides.get(channel);
	}

	@Override public int getRowCount() { return lines.size(); }
	@Override public int getColumnCount() { return COLUMNS.length; }
	@Override public String getColumnName(int column) { return COLUMNS[column]; }

	@Override
	public Object getValueAt(int row, int column)
	{
		Line line = lines.get(row);
		return column == 0 ? line.label : column == 1 ? line.mine : line.incoming;
	}

	boolean changed(int row)
	{
		return comparing && lines.get(row).changed();
	}

	private static final class Line
	{
		final String label;
		final Object mine;
		final Object incoming;
		boolean inherited;

		Line(String label, Object mine, Object incoming)
		{
			this.label = label;
			this.mine = mine;
			this.incoming = incoming;
		}

		boolean changed()
		{
			return !Objects.equals(mine, incoming);
		}
	}

	private final class Renderer extends DefaultTableCellRenderer
	{
		Renderer()
		{
			putClientProperty("html.disable", true);
		}

		@Override
		public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int col)
		{
			super.getTableCellRendererComponent(table, value, false, false, row, col);
			Line line = lines.get(row);
			boolean colorRow = line.mine instanceof Color || line.incoming instanceof Color;
			boolean difference = changed(row);
			setBorder(BorderFactory.createEmptyBorder(0, col == 0 && colorRow ? 20 : 7, 0, 5));
			setBackground(difference ? ColorScheme.DARK_GRAY_HOVER_COLOR : table.getBackground());
			setForeground(difference && col == 0 ? ColorScheme.BRAND_ORANGE : value == null ? Color.GRAY : ColorScheme.TEXT_COLOR);
			setIcon(null);
			if (value instanceof Color)
			{
				Color color = (Color) value;
				String hex = HighlightShare.hex(color);
				boolean inherited = col == 1 && line.inherited;
				setIcon(new Swatch(color));
				setText("#" + hex.substring(3) + "  " + Math.round(color.getAlpha() * 100f / 255) + "%" + (inherited ? "  default" : ""));
				setToolTipText(hex + "  ·  " + (inherited ? "Plugin default" : "Saved color") + "  ·  Alpha " + color.getAlpha());
			}
			else
			{
				if (value == null) setText("—");
				setToolTipText(value == null ? null : getColumnName(col) + " · " + value);
			}
			return this;
		}
	}

	private static final class Swatch implements Icon
	{
		final Color color;

		Swatch(Color color) { this.color = color; }
		@Override public int getIconWidth() { return 26; }
		@Override public int getIconHeight() { return 14; }

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			g.setColor(ColorScheme.BORDER_COLOR);
			g.drawRect(x, y, 25, 13);
			for (int i = 0; i < 6; i++)
			{
				for (int j = 0; j < 3; j++)
				{
					g.setColor((i + j) % 2 == 0 ? Color.WHITE : Color.LIGHT_GRAY);
					g.fillRect(x + 1 + i * 4, y + 1 + j * 4, 4, 4);
				}
			}
			g.setColor(color);
			g.fillRect(x + 1, y + 1, 24, 12);
		}
	}
}
