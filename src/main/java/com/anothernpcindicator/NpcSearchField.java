package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import org.apache.commons.text.similarity.LevenshteinDistance;

/** Autocomplete for adding tags. Only the chosen canonical name goes through the normal lookup. */
final class NpcSearchField extends JTextField
{
	private static final int LIMIT = 6;
	private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
	private final JPopupMenu popup = new JPopupMenu();
	private final JList<String> suggestions = new JList<>();
	private final JLabel noResults = new JLabel("No name matches. Try an ID.");
	private final Timer debounce = new Timer(140, e -> search());
	private final Runnable requestNames;
	private List<String> names = List.of();
	private boolean loading;
	private boolean searchRequested;
	private SwingWorker<List<String>, Void> worker;

	NpcSearchField(Runnable requestNames)
	{
		this.requestNames = requestNames;
		debounce.setRepeats(false);
		setToolTipText("Type part of an NPC name or enter an exact ID");
		suggestions.setFocusable(false);
		suggestions.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		suggestions.setBorder(BorderFactory.createEmptyBorder());
		suggestions.setFont(getFont());
		suggestions.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		suggestions.setForeground(ColorScheme.TEXT_COLOR);
		suggestions.setSelectionBackground(ColorScheme.MEDIUM_GRAY_COLOR);
		suggestions.setSelectionForeground(Color.WHITE);
		suggestions.setFixedCellHeight(24);
		popup.setFocusable(false);
		// The default menu layout centers a short list at its preferred width.
		popup.setLayout(new BorderLayout());
		popup.setBorder(BorderFactory.createLineBorder(ColorScheme.MEDIUM_GRAY_COLOR));
		int indent = Math.max(0, getInsets().left - popup.getInsets().left);
		Border padding = BorderFactory.createEmptyBorder(0, indent, 0, indent);
		DefaultListCellRenderer renderer = new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused)
			{
				super.getListCellRendererComponent(list, value, index, selected, focused);
				setBorder(padding);
				return this;
			}
		};
		renderer.putClientProperty("html.disable", true);
		suggestions.setCellRenderer(renderer);
		suggestions.getAccessibleContext().setAccessibleName("Matching NPC names");
		noResults.setBorder(padding);
		noResults.setOpaque(true);
		noResults.setBackground(suggestions.getBackground());
		noResults.setForeground(Color.LIGHT_GRAY);
		noResults.setFont(getFont());
		getDocument().addDocumentListener(new DocumentListener()
		{
			public void insertUpdate(DocumentEvent event) { changed(); }
			public void removeUpdate(DocumentEvent event) { changed(); }
			public void changedUpdate(DocumentEvent event) { changed(); }
		});
		addFocusListener(new FocusAdapter()
		{
			@Override public void focusLost(FocusEvent e) { hideSuggestions(); }
			@Override public void focusGained(FocusEvent e) { changed(); }
		});
		addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent event)
			{
				int key = event.getKeyCode();
				if (key == KeyEvent.VK_ESCAPE)
				{
					dismiss();
					event.consume();
				}
				else if (popup.isVisible() && !suggestions.getSelectionModel().isSelectionEmpty()
					&& (key == KeyEvent.VK_DOWN || key == KeyEvent.VK_UP))
				{
					int step = key == KeyEvent.VK_DOWN ? 1 : -1;
					suggestions.setSelectedIndex(Math.floorMod(suggestions.getSelectedIndex() + step, suggestions.getModel().getSize()));
					event.consume();
				}
			}
		});
		MouseAdapter pointer = new MouseAdapter()
		{
			@Override public void mouseEntered(MouseEvent event) { selectAt(event.getPoint()); }
			@Override public void mouseMoved(MouseEvent event) { selectAt(event.getPoint()); }

			@Override
			public void mousePressed(MouseEvent event)
			{
				if (SwingUtilities.isLeftMouseButton(event) && selectAt(event.getPoint())) postActionEvent();
			}
		};
		suggestions.addMouseListener(pointer);
		suggestions.addMouseMotionListener(pointer);
	}

	private boolean selectAt(Point point)
	{
		// locationToIndex also returns the nearest row for points outside the list.
		int index = suggestions.locationToIndex(point);
		if (index < 0 || !suggestions.getCellBounds(index, index).contains(point)) return false;
		if (index != suggestions.getSelectedIndex()) suggestions.setSelectedIndex(index);
		return true;
	}

	void acceptSelection()
	{
		// Clicking Add can take focus and close the popup before the button event fires.
		if (suggestions.getSelectedValue() != null) setText(suggestions.getSelectedValue());
		dismiss();
	}

	void dismiss()
	{
		suggestions.clearSelection();
		hideSuggestions();
	}

	private void hideSuggestions()
	{
		searchRequested = false;
		debounce.stop();
		if (worker != null) worker.cancel(false);
		worker = null;
		popup.setVisible(false);
	}

	void resetSearch()
	{
		dismiss();
		loading = false;
		names = List.of();
		setText("");
	}

	private void changed()
	{
		dismiss();
		String text = getText().strip();
		if (hasFocus() && text.length() >= 2 && !text.chars().allMatch(Character::isDigit))
		{
			searchRequested = true;
			debounce.restart();
		}
	}

	void namesLoaded(List<String> names)
	{
		loading = false;
		this.names = names;
		if (!names.isEmpty() && searchRequested) search();
	}

	private void search()
	{
		if (!isShowing() || !hasFocus() || !isEnabled() || loading) return;
		if (names.isEmpty())
		{
			loading = true;
			requestNames.run();
			return;
		}
		String input = getText();
		List<String> snapshot = names;
		worker = new SwingWorker<List<String>, Void>()
		{
			@Override
			protected List<String> doInBackground()
			{
				return matches(input, snapshot, this::isCancelled);
			}

			@Override
			protected void done()
			{
				if (worker != this || isCancelled()) return;
				worker = null;
				try
				{
					List<String> options = get();
					if (!hasFocus() || !isShowing()) return;
					prepareSuggestions(options).show(NpcSearchField.this, 0, getHeight());
				}
				catch (ExecutionException | InterruptedException ex)
				{
					setToolTipText("Suggestions unavailable. Enter an exact name or ID.");
				}
			}
		};
		worker.execute();
	}

	JPopupMenu prepareSuggestions(List<String> options)
	{
		popup.removeAll();
		suggestions.setListData(options.toArray(new String[0]));
		if (!options.isEmpty()) suggestions.setSelectedIndex(0);
		popup.add(options.isEmpty() ? noResults : suggestions, BorderLayout.CENTER);
		Insets border = popup.getInsets();
		int height = Math.max(1, options.size()) * suggestions.getFixedCellHeight() + border.top + border.bottom;
		popup.setPopupSize(getParent().getWidth(), height);
		return popup;
	}

	static List<String> matches(String input, List<String> names, BooleanSupplier cancelled)
	{
		String exact = input.strip();
		String query = normalize(exact);
		if (query.length() < 2 || query.chars().allMatch(Character::isDigit)) return List.of();
		LevenshteinDistance distance = new LevenshteinDistance(query.length() < 5 ? 1 : 2);
		String[] terms = query.split(" ");
		List<Match> results = new ArrayList<>();
		for (String name : names)
		{
			if (cancelled.getAsBoolean()) return List.of();
			if (name.startsWith("\0")) continue;
			int rank = name.equalsIgnoreCase(exact) ? 0 : rank(query, terms, normalize(name), distance);
			if (rank >= 0) results.add(new Match(name, rank));
		}
		results.sort(Comparator.comparingInt((Match match) -> match.rank)
			.thenComparingInt(match -> match.name.length()).thenComparing(match -> match.name, String.CASE_INSENSITIVE_ORDER));
		return results.stream().limit(LIMIT).map(match -> match.name).collect(Collectors.toList());
	}

	private static String normalize(String text)
	{
		return SEPARATORS.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
	}

	private static int rank(String query, String[] terms, String name, LevenshteinDistance distance)
	{
		if (name.startsWith(query)) return 1;
		if (name.contains(" " + query)) return 2;
		if (name.contains(query)) return 3;
		if (terms.length > 1)
		{
			int term = 0;
			for (String word : name.split(" "))
			{
				if (word.startsWith(terms[term])) term++;
				if (term == terms.length) return 4;
			}
		}
		if (query.length() < 4 || query.length() > name.length() + 2) return -1;
		int edits = distance.apply(query, name);
		if (edits >= 0) return 4 + edits;
		if (terms.length > 1 || !name.contains(" ")) return -1;
		for (String word : name.split(" "))
		{
			if (distance.apply(query, word) == 1) return 6;
		}
		return -1;
	}

	private static final class Match
	{
		final String name;
		final int rank;

		Match(String name, int rank)
		{
			this.name = name;
			this.rank = rank;
		}
	}
}
