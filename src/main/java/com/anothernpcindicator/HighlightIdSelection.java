package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;

/** Draft selection. Nothing is applied until the player confirms the dialog. */
final class HighlightIdSelection extends JPanel
{
	private final JRadioButton all = new JRadioButton("All matching IDs, including future IDs");
	private final JRadioButton only = new JRadioButton("Only checked IDs");
	private final Map<Integer, JCheckBox> boxes = new TreeMap<>();
	private final Set<Integer> checked = new TreeSet<>();
	private final JButton checkAll = new JButton("Check all");
	private final JButton clear = new JButton("Clear");

	HighlightIdSelection(Set<Integer> current, List<PreviewVariant> variants)
	{
		super(new BorderLayout(0, 6));
		ButtonGroup mode = new ButtonGroup();
		mode.add(all);
		mode.add(only);
		all.setSelected(current == null);
		only.setSelected(current != null);
		JPanel modes = new JPanel();
		modes.setLayout(new BoxLayout(modes, BoxLayout.Y_AXIS));
		modes.add(all);
		modes.add(only);
		add(modes, BorderLayout.NORTH);

		Map<Integer, String> labels = new TreeMap<>();
		for (PreviewVariant variant : variants) labels.put(variant.id, variant.toString());
		if (current != null)
		{
			for (int id : current) labels.putIfAbsent(id, "ID " + id + " · saved");
		}
		checked.addAll(current == null ? labels.keySet() : current);
		JPanel items = new JPanel();
		items.setLayout(new BoxLayout(items, BoxLayout.Y_AXIS));
		labels.forEach((id, label) ->
		{
			JCheckBox box = new JCheckBox(label);
			box.addActionListener(e ->
			{
				if (box.isSelected()) checked.add(id);
				else checked.remove(id);
			});
			boxes.put(id, box);
			items.add(box);
		});
		if (labels.isEmpty()) items.add(new JLabel("No matching IDs found in the current cache or scene."));
		only.addItemListener(e -> updateMode());
		if (labels.size() > 1)
		{
			JPanel actions = new JPanel();
			actions.add(checkAll);
			actions.add(clear);
			add(actions, BorderLayout.SOUTH);
			checkAll.addActionListener(e -> { checked.addAll(boxes.keySet()); updateMode(); });
			clear.addActionListener(e -> { checked.clear(); updateMode(); });
		}
		updateMode();
		JScrollPane scroll = new JScrollPane(items);
		scroll.setPreferredSize(new Dimension(285, Math.min(245, items.getPreferredSize().height + 6)));
		add(scroll, BorderLayout.CENTER);
	}

	private void updateMode()
	{
		boolean editable = only.isSelected();
		checkAll.setEnabled(editable);
		clear.setEnabled(editable);
		boxes.forEach((id, box) ->
		{
			box.setEnabled(editable);
			box.setSelected(!editable || checked.contains(id));
		});
	}

	Set<Integer> selection()
	{
		return all.isSelected() ? null : Set.copyOf(checked);
	}
}
