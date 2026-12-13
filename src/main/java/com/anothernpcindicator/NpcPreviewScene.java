package com.anothernpcindicator;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.runelite.api.Perspective;
import net.runelite.api.geometry.RectangleUnion;
import net.runelite.api.model.Jarvis;

/** A fixed three-quarter view. Repaint and color changes reuse the projected model and silhouettes. */
final class NpcPreviewScene
{
	static final int WIDTH = 184, HEIGHT = 134;
	private static final double YAW = Math.toRadians(30), PITCH = Math.toRadians(25);
	private static final double SIN_YAW = Math.sin(YAW), COS_YAW = Math.cos(YAW);
	private static final double SIN_PITCH = Math.sin(PITCH), COS_PITCH = Math.cos(PITCH);
	private final BufferedImage model = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
	private final Shape tile, southwest, hull, clickbox;
	private final Shape[] outlines;
	private final double scale, offsetX, offsetY;

	NpcPreviewScene(NpcPreviewMesh mesh)
	{
		double half = mesh.tiles * Perspective.LOCAL_TILE_SIZE / 2.0;
		double minX = mesh.x[0], maxX = minX, minY = mesh.y[0], maxY = minY, minZ = mesh.z[0], maxZ = minZ;
		for (int i = 1; i < mesh.x.length; i++)
		{
			minX = Math.min(minX, mesh.x[i]);
			maxX = Math.max(maxX, mesh.x[i]);
			minY = Math.min(minY, mesh.y[i]);
			maxY = Math.max(maxY, mesh.y[i]);
			minZ = Math.min(minZ, mesh.z[i]);
			maxZ = Math.max(maxZ, mesh.z[i]);
		}
		// Include both the footprint and the projected bounding box when fitting the image.
		Rectangle2D bounds = new Rectangle2D.Double(0, 0, 0, 0);
		List<double[]> corners = new ArrayList<>(8);
		for (double x : new double[]{minX, maxX})
		{
			for (double z : new double[]{minZ, maxZ})
			{
				for (double y : new double[]{minY, maxY})
				{
					corners.add(new double[]{x, y, z});
					bounds.add(screenX(x, z), screenY(x, y, z));
				}
			}
		}
		for (double x : new double[]{-half, half})
		{
			for (double z : new double[]{-half, half})
			{
				bounds.add(screenX(x, z), screenY(x, 0, z));
			}
		}
		int padding = 2 * (BorderWidths.MAX + 1);
		scale = Math.min((WIDTH - padding) / bounds.getWidth(), (HEIGHT - padding) / bounds.getHeight());
		offsetX = WIDTH * .5 - scale * bounds.getCenterX();
		offsetY = HEIGHT * .5 - scale * bounds.getCenterY();
		tile = floor(-half, half);
		southwest = floor(-half, -half + Perspective.LOCAL_TILE_SIZE);
		int[] vx = new int[mesh.x.length], vy = new int[vx.length];
		double[] depth = new double[vx.length];
		for (int i = 0; i < vx.length; i++)
		{
			vx[i] = px(mesh.x[i], mesh.z[i]);
			vy[i] = py(mesh.x[i], mesh.y[i], mesh.z[i]);
			depth[i] = SIN_PITCH * mesh.y[i] + COS_PITCH * (COS_YAW * mesh.z[i] - SIN_YAW * mesh.x[i]);
		}
		hull = Jarvis.convexHull(vx, vy);
		int[] bx = new int[8], by = new int[8];
		for (int i = 0; i < corners.size(); i++)
		{
			double[] p = corners.get(i);
			bx[i] = px(p[0], p[2]);
			by[i] = py(p[0], p[1], p[2]);
		}
		Shape box = Jarvis.convexHull(bx, by);
		List<RectangleUnion.Rectangle> faceBounds = drawModel(mesh, vx, vy, depth);
		if (!mesh.boundingBox && box != null && !faceBounds.isEmpty())
		{
			Area clipped = new Area(RectangleUnion.union(faceBounds));
			clipped.intersect(new Area(box));
			box = clipped;
		}
		clickbox = box;
		outlines = buildOutlines();
	}

	private List<RectangleUnion.Rectangle> drawModel(NpcPreviewMesh mesh, int[] vx, int[] vy, double[] depth)
	{
		Integer[] faces = new Integer[mesh.a.length];
		Arrays.setAll(faces, i -> i);
		Arrays.sort(faces, Comparator.<Integer>comparingDouble(i -> depth[mesh.a[i]] + depth[mesh.b[i]] + depth[mesh.c[i]]).reversed());
		List<RectangleUnion.Rectangle> rectangles = new ArrayList<>();
		Graphics2D g = model.createGraphics();
		try
		{
			Polygon face = new Polygon();
			for (int i : faces)
			{
				Color color = mesh.faceColor(i);
				if (color == null) continue;
				int a = mesh.a[i], b = mesh.b[i], c = mesh.c[i];
				face.reset();
				face.addPoint(vx[a], vy[a]);
				face.addPoint(vx[b], vy[b]);
				face.addPoint(vx[c], vy[c]);
				g.setColor(color);
				g.fill(face);
				if (!mesh.boundingBox)
				{
					Rectangle r = face.getBounds();
					rectangles.add(new RectangleUnion.Rectangle(r.x - 2, r.y - 2, r.x + r.width + 2, r.y + r.height + 2));
				}
			}
		}
		finally
		{
			g.dispose();
		}
		return rectangles;
	}

	// Compute distances once on the preview worker. Repainting at any supported width takes one fill.
	private Shape[] buildOutlines()
	{
		int[] horizontal = model.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
		for (int y = 0; y < HEIGHT; y++)
		{
			int start = y * WIDTH;
			int distance = WIDTH;
			for (int x = 0; x < WIDTH; x++)
			{
				distance = (horizontal[start + x] >>> 24) == 0 ? distance + 1 : 0;
				horizontal[start + x] = distance;
			}
			for (int i = start + WIDTH - 2; i >= start; i--)
			{
				horizontal[i] = Math.min(horizontal[i], horizontal[i + 1] + 1);
			}
		}
		int[] squaredDistances = new int[horizontal.length];
		for (int y = 0; y < HEIGHT; y++)
		{
			int firstRow = Math.max(0, y - BorderWidths.MAX);
			int lastRow = Math.min(HEIGHT - 1, y + BorderWidths.MAX);
			for (int x = 0; x < WIDTH; x++)
			{
				int i = y * WIDTH + x;
				int best = horizontal[i] * horizontal[i];
				for (int row = firstRow; best > 1 && row <= lastRow; row++)
				{
					int dx = horizontal[row * WIDTH + x];
					int dy = row - y;
					best = Math.min(best, dx * dx + dy * dy);
				}
				squaredDistances[i] = best;
			}
		}
		Shape[] edges = new Shape[BorderWidths.MAX + 1];
		for (int width = 1; width <= BorderWidths.MAX; width++)
		{
			edges[width] = silhouetteEdge(squaredDistances, width);
		}
		return edges;
	}

	private static Shape silhouetteEdge(int[] squaredDistances, int width)
	{
		Path2D edge = new Path2D.Float();
		for (int y = 0; y < HEIGHT; y++)
		{
			int start = -1;
			for (int x = 0; x <= WIDTH; x++)
			{
				int distance = x == WIDTH ? 0 : squaredDistances[y * WIDTH + x];
				boolean border = distance > 0 && distance <= width * width;
				if (border && start < 0) start = x;
				if (!border && start >= 0)
				{
					edge.moveTo(start, y);
					edge.lineTo(x, y);
					edge.lineTo(x, y + 1);
					edge.lineTo(start, y + 1);
					edge.closePath();
					start = -1;
				}
			}
		}
		return edge;
	}

	private static double screenX(double x, double z) { return COS_YAW * x + SIN_YAW * z; }
	private static double screenY(double x, double y, double z) { return COS_PITCH * y - SIN_PITCH * (COS_YAW * z - SIN_YAW * x); }
	private int px(double x, double z) { return (int) Math.round(offsetX + scale * screenX(x, z)); }
	private int py(double x, double y, double z) { return (int) Math.round(offsetY + scale * screenY(x, y, z)); }

	private Polygon floor(double min, double max)
	{
		return new Polygon(new int[]{px(min, min), px(max, min), px(max, max), px(min, max)},
			new int[]{py(min, 0, min), py(max, 0, min), py(max, 0, max), py(min, 0, max)}, 4);
	}

	void paint(Graphics2D g, NameOutlines.Rule rule, Map<HighlightColor, Color> defaults, BorderWidths widths, boolean groupVisible)
	{
		g.drawImage(model, 0, 0, null);
		if (!groupVisible || !rule.visible) return;
		for (HighlightStyle style : NameOutlineOverlay.DRAW_ORDER)
		{
			if (!rule.enabled.contains(style)) continue;
			Shape shape;
			switch (style)
			{
				case OUTLINE:
					g.setColor(rule.color(HighlightColor.OUTLINE_BORDER, defaults));
					g.fill(outlines[widths.outline]);
					continue;
				case HULL:
				case AREA: shape = hull; break;
				case CLICKBOX: shape = clickbox; break;
				case SW_TILE:
				case SW_TRUE_TILE: shape = southwest; break;
				default: shape = tile;
			}
			if (shape != null) NameOutlineOverlay.paintShape(g, shape, style, rule, defaults, widths);
		}
	}
}
