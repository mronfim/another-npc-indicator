package com.anothernpcindicator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import net.runelite.client.ui.ColorScheme;

/** EDT-owned editor component. The client thread only reads cancellation state. */
final class NpcModelPreview extends JPanel
{
	private final Runnable reload;
	private final JLabel caption = new JLabel("Loading NPC model…", SwingConstants.CENTER);
	private final JPanel footer = new JPanel(new BorderLayout(0, 2));
	private final JPanel variantRow = new JPanel(new BorderLayout(4, 0));
	private final JComboBox<PreviewVariant> variants = new JComboBox<>();
	final Integer preferredId;
	private boolean populating;
	private final JPanel retryRow = new JPanel();
	private NameOutlines.Rule appearance;
	private Map<HighlightColor, Color> defaults;
	private BorderWidths borderWidths;
	private boolean groupVisible;
	private volatile boolean active = true;
	private volatile int generation;
	private boolean inViewport;
	private NpcPreviewScene scene;
	private int displayedId;
	private SwingWorker<NpcPreviewScene, Void> worker;

	NpcModelPreview(Integer preferredId, Consumer<Integer> chooseVariant, Runnable reload)
	{
		super(new BorderLayout());
		this.reload = reload;
		this.preferredId = preferredId;
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		caption.setForeground(Color.LIGHT_GRAY);
		footer.setOpaque(false);
		footer.add(caption, BorderLayout.NORTH);
		variantRow.setOpaque(false);
		JLabel label = new JLabel("Model");
		label.setLabelFor(variants);
		variantRow.add(label, BorderLayout.WEST);
		variants.getAccessibleContext().setAccessibleName("Preview model");
		variants.setToolTipText("Choose the model shown for this name tag");
		variants.addActionListener(e ->
		{
			PreviewVariant selected = (PreviewVariant) variants.getSelectedItem();
			if (active && !populating && selected != null) chooseVariant.accept(selected.id);
		});
		variantRow.add(variants, BorderLayout.CENTER);
		variantRow.setVisible(false);
		footer.add(variantRow, BorderLayout.CENTER);
		add(footer, BorderLayout.SOUTH);
		JButton retry = new JButton("Retry preview");
		retryRow.setOpaque(false);
		retryRow.add(retry);
		retryRow.setVisible(false);
		footer.add(retryRow, BorderLayout.SOUTH);
		sizeForModel();
		retry.addActionListener(e ->
		{
			retryRow.setVisible(false);
			caption.setText("Loading NPC model…");
			sizeForModel();
			if (active && inViewport) reload.run();
		});
	}

	void showVariants(List<PreviewVariant> choices)
	{
		if (!active || (choices.size() < 2 && preferredId == null)) return;
		populating = true;
		variants.removeAllItems();
		variants.addItem(PreviewVariant.AUTOMATIC);
		for (PreviewVariant choice : choices)
		{
			variants.addItem(choice);
			if (Objects.equals(preferredId, choice.id)) variants.setSelectedItem(choice);
		}
		populating = false;
		variantRow.setVisible(true);
		sizeForModel();
	}

	private void sizeForModel()
	{
		setPreferredSize(new Dimension(1, NpcPreviewScene.HEIGHT + footer.getPreferredSize().height));
		revalidate();
	}

	void settings(NameOutlines.Rule rule, Map<HighlightColor, Color> colors, BorderWidths borderWidths, boolean visible)
	{
		appearance = rule.copyAs(rule.name);
		defaults = colors;
		this.borderWidths = borderWidths;
		groupVisible = visible;
		repaint();
	}

	boolean hasScope(Set<Integer> ids)
	{
		return appearance != null && Objects.equals(appearance.includedIds(), ids);
	}

	void pickerColor(HighlightColor channel, Color color)
	{
		appearance.changeColor(channel, color, false);
		repaint();
	}

	boolean active()
	{
		return active;
	}

	int generation()
	{
		return generation;
	}

	void setInViewport(boolean visible)
	{
		if (!active || visible == inViewport) return;
		inViewport = visible;
		if (!visible) cancelLoad();
		else if (scene == null && !retryRow.isVisible()) reload.run();
	}

	boolean hasScene()
	{
		return scene != null;
	}

	void discardScene()
	{
		if (inViewport || scene == null) return;
		scene = null;
		caption.setText("Loading NPC model…");
	}

	private void cancelLoad()
	{
		// Returning to the same editor must not revive an older queued mesh or variant list.
		generation++;
		if (worker != null)
		{
			worker.cancel(false);
			worker = null;
		}
	}

	void release()
	{
		active = false;
		cancelLoad();
		scene = null;
	}

	void showMesh(NpcPreviewMesh mesh)
	{
		if (!active) return;
		if (mesh == null)
		{
			unavailable();
			return;
		}
		worker = new SwingWorker<NpcPreviewScene, Void>()
		{
			@Override
			protected NpcPreviewScene doInBackground()
			{
				return new NpcPreviewScene(mesh);
			}

			@Override
			protected void done()
			{
				if (worker != this || !active || isCancelled()) return;
				worker = null;
				try
				{
					showScene(mesh.definition, get());
				}
				catch (ExecutionException | InterruptedException ex)
				{
					unavailable();
				}
			}
		};
		worker.execute();
	}

	void showScene(int id, NpcPreviewScene result)
	{
		if (!active || !inViewport) return;
		scene = result;
		displayedId = id;
		caption.setText("NPC ID " + id + (appearance.includesId(id) ? "" : " · excluded"));
		repaint();
	}

	private void unavailable()
	{
		caption.setText("Preview unavailable");
		retryRow.setVisible(true);
		setPreferredSize(null);
		revalidate();
		repaint();
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		super.paintComponent(graphics);
		if (scene == null || appearance == null) return;
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			int height = getHeight() - footer.getPreferredSize().height;
			double scale = Math.min(getWidth() / (double) NpcPreviewScene.WIDTH, height / (double) NpcPreviewScene.HEIGHT);
			g.translate((getWidth() - NpcPreviewScene.WIDTH * scale) / 2, (height - NpcPreviewScene.HEIGHT * scale) / 2);
			g.scale(scale, scale);
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			scene.paint(g, appearance, defaults, borderWidths, groupVisible && appearance.includesId(displayedId));
		}
		finally
		{
			g.dispose();
		}
	}
}
