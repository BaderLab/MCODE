package org.cytoscape.mcode.internal.spike;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingParameters;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingResult;
import ca.utoronto.tdccbr.mcode.internal.bundling.ForceDirectedEdgeBundler;

/**
 * Renders a synthetic hairball before and after bundling to PNG files, for eyeballing the engine's
 * output outside Cytoscape. Usage: {@code RenderSpike <outDir> [stiffness] [stepSize] [smoothing]}.
 */
public class RenderSpike {

	public static void main(String[] args) throws Exception {
		File out = new File(args.length > 0 ? args[0] : ".");
		BundlingParameters.Builder b = BundlingParameters.builder();
		if (args.length > 1) b.stiffness(Double.parseDouble(args[1]));
		if (args.length > 2) b.stepSize(Double.parseDouble(args[2]));
		if (args.length > 3) b.smoothing(Double.parseDouble(args[3]));
		if (args.length > 4) b.compatibilityThreshold(Double.parseDouble(args[4]));
		if (args.length > 5) b.maxPartners(Integer.parseInt(args[5]));
		if (args.length > 6) b.softening(Double.parseDouble(args[6]));
		BundlingParameters params = b.build();
		String suffix = args.length > 7 ? args[7] : "";

		HairballGenerator.Graph g = HairballGenerator.generate(40, 25, 600, 0.6, 4000, 42);
		double[][] pos = HairballGenerator.clusterLayout(g, 7);
		List<Integer> idx = new ArrayList<>();
		for (int e = 0; e < g.edgeCount(); e++) {
			int a = g.clusterOf[g.edgeSource[e]], c = g.clusterOf[g.edgeTarget[e]];
			if (a < 0 || c < 0 || a != c)
				idx.add(e);
		}
		int m = idx.size();
		double[] x0 = new double[m], y0 = new double[m], x1 = new double[m], y1 = new double[m];
		int[] bucket = new int[m];
		for (int k = 0; k < m; k++) {
			int e = idx.get(k), s = g.edgeSource[e], t = g.edgeTarget[e];
			x0[k] = pos[0][s]; y0[k] = pos[1][s]; x1[k] = pos[0][t]; y1[k] = pos[1][t];
			int a = g.clusterOf[s] + 1, c = g.clusterOf[t] + 1;
			bucket[k] = Math.min(a, c) * (g.clusterCount + 1) + Math.max(a, c);
		}
		System.out.println(g.nodeCount + " nodes, " + g.edgeCount() + " edges, " + m + " inter-cluster edges, params "
				+ params);

		BundlingResult bucketed = new ForceDirectedEdgeBundler(params).bundle(x0, y0, x1, y1, bucket, null);
		BundlingResult allPairs = new ForceDirectedEdgeBundler(params).bundle(x0, y0, x1, y1, null, null);
		System.out.println("bucketed:  " + bucketed + stats(bucketed, x0, y0, x1, y1));
		System.out.println("all-pairs: " + allPairs + stats(allPairs, x0, y0, x1, y1));

		render(new File(out, "render_straight.png"), pos, x0, y0, x1, y1, null);
		render(new File(out, "render_bucketed" + suffix + ".png"), pos, x0, y0, x1, y1, bucketed);
		render(new File(out, "render_allpairs" + suffix + ".png"), pos, x0, y0, x1, y1, allPairs);
	}

	/** Mean and max lateral deviation of the polylines relative to the straight edge length. */
	static String stats(BundlingResult r, double[] x0, double[] y0, double[] x1, double[] y1) {
		double sum = 0, max = 0;
		int unmoved = 0;
		for (int e = 0; e < r.edgeCount(); e++) {
			double dx = x1[e] - x0[e], dy = y1[e] - y0[e], len = Math.hypot(dx, dy);
			if (len < 1e-9) continue;
			double dev = 0;
			for (int k = 0; k < r.pointCount(e); k++) {
				double px = r.xs(e)[k] - x0[e], py = r.ys(e)[k] - y0[e];
				dev = Math.max(dev, Math.abs(px * dy - py * dx) / len);
			}
			if (dev < 1e-6 * len) unmoved++;
			sum += dev / len;
			max = Math.max(max, dev / len);
		}
		return String.format(java.util.Locale.ROOT, "  lateral deviation/length: mean=%.3f max=%.3f  unmoved edges=%d/%d",
				sum / r.edgeCount(), max, unmoved, r.edgeCount());
	}

	static void render(File file, double[][] pos, double[] x0, double[] y0, double[] x1, double[] y1,
			BundlingResult r) throws Exception {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int i = 0; i < pos[0].length; i++) {
			minX = Math.min(minX, pos[0][i]); maxX = Math.max(maxX, pos[0][i]);
			minY = Math.min(minY, pos[1][i]); maxY = Math.max(maxY, pos[1][i]);
		}
		int size = 1600, margin = 40;
		double scale = (size - 2 * margin) / Math.max(maxX - minX, maxY - minY);
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
		Graphics2D gr = img.createGraphics();
		gr.setColor(Color.WHITE);
		gr.fillRect(0, 0, size, size);
		gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		gr.setStroke(new BasicStroke(0.8f));
		gr.setColor(new Color(0, 0, 160, 28));
		for (int e = 0; e < x0.length; e++) {
			Path2D.Double path = new Path2D.Double();
			if (r == null) {
				path.moveTo(tx(x0[e], minX, scale, margin), tx(y0[e], minY, scale, margin));
				path.lineTo(tx(x1[e], minX, scale, margin), tx(y1[e], minY, scale, margin));
			} else {
				double[] xs = r.xs(e), ys = r.ys(e);
				path.moveTo(tx(xs[0], minX, scale, margin), tx(ys[0], minY, scale, margin));
				for (int k = 1; k < xs.length; k++)
					path.lineTo(tx(xs[k], minX, scale, margin), tx(ys[k], minY, scale, margin));
			}
			gr.draw(path);
		}
		gr.setColor(new Color(200, 40, 40));
		for (int i = 0; i < pos[0].length; i++)
			gr.fillOval((int) tx(pos[0][i], minX, scale, margin) - 1, (int) tx(pos[1][i], minY, scale, margin) - 1, 3, 3);
		gr.dispose();
		ImageIO.write(img, "png", file);
		System.out.println("wrote " + file);
	}

	static double tx(double v, double min, double scale, int margin) {
		return (v - min) * scale + margin;
	}
}
