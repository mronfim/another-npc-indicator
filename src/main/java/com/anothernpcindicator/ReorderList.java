package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.dnd.DragSource;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;

/** A vertical list with one drag handle per row, including rows with expanded editors. */
final class ReorderList extends JPanel
{
	private final List<JPanel> items = new ArrayList<>();
	private final Consumer<List<String>> reordered;
	private int insertion = -1;

	ReorderList(int gap, Consumer<List<String>> reordered)
	{
		super(new DynamicGridLayout(0, 1, 0, gap));
		this.reordered = reordered;
		setOpaque(false);
	}

	void addItem(String key, JPanel item, JPanel header, String description)
	{
		item.setName(key);
		int index = items.size();
		items.add(item);
		add(item);
		JLabel grip = new JLabel()
		{
			@Override
			protected void paintComponent(Graphics graphics)
			{
				if (items.size() < 2) return;
				graphics.setColor(ColorScheme.LIGHT_GRAY_COLOR);
				for (int y = getHeight() / 2 - 5; y <= getHeight() / 2 + 3; y += 4)
				{
					graphics.fillRect(3, y, 2, 2);
					graphics.fillRect(7, y, 2, 2);
				}
			}
		};
		grip.setPreferredSize(new Dimension(12, 18));
		grip.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
		grip.setToolTipText("Drag to reorder " + description);
		grip.getAccessibleContext().setAccessibleName(grip.getToolTipText());
		grip.setAutoscrolls(true);
		MouseAdapter drag = new MouseAdapter()
		{
			private Point pressed;

			@Override
			public void mousePressed(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && items.size() > 1) pressed = e.getPoint();
			}

			@Override
			public void mouseDragged(MouseEvent e)
			{
				if (pressed == null || (insertion < 0 && pressed.distance(e.getPoint()) < DragSource.getDragThreshold())) return;
				Point point = SwingUtilities.convertPoint(grip, e.getPoint(), ReorderList.this);
				int y = Math.max(0, Math.min(point.y, getHeight()));
				scrollRectToVisible(new Rectangle(0, y - 14, 1, 28));
				insertion = dropPosition(point);
				repaint();
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (pressed == null || !SwingUtilities.isLeftMouseButton(e)) return;
				pressed = null;
				int target = insertion < 0 ? -1 : dropPosition(SwingUtilities.convertPoint(grip, e.getPoint(), ReorderList.this));
				insertion = -1;
				repaint();
				if (target >= 0 && isShowing()) moveItem(index, target);
			}
		};
		grip.addMouseListener(drag);
		grip.addMouseMotionListener(drag);
		header.add(grip, BorderLayout.WEST);
	}

	int dropPosition(Point point)
	{
		if (point.x < 0 || point.x > getWidth() || point.y < -8 || point.y > getHeight() + 8) return -1;
		for (int i = 0; i < items.size(); i++)
		{
			JPanel row = items.get(i);
			if (point.y < row.getY() + row.getHeight() / 2) return i;
		}
		return items.size();
	}

	void moveItem(int from, int before)
	{
		int to = before > from ? before - 1 : before;
		if (from == to) return;
		List<String> keys = new ArrayList<>();
		for (JPanel row : items) keys.add(row.getName());
		String moved = keys.remove(from);
		keys.add(to, moved);
		reordered.accept(List.copyOf(keys));
	}

	@Override
	protected void paintChildren(Graphics graphics)
	{
		super.paintChildren(graphics);
		if (insertion < 0) return;
		int y = insertion == items.size() ? getHeight() - 2 : Math.max(0, items.get(insertion).getY() - 2);
		graphics.setColor(ColorScheme.BRAND_ORANGE);
		graphics.fillRect(getInsets().left, y, getWidth() - getInsets().left, 2);
	}
}
