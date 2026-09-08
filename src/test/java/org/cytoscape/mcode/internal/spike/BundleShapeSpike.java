package org.cytoscape.mcode.internal.spike;

import java.io.File;
import java.util.Random;

import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingParameters;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingResult;
import ca.utoronto.tdccbr.mcode.internal.bundling.ForceDirectedEdgeBundler;

/**
 * Renders the case the cluster layout produces: three cluster disks with random edges between them.
 * The inter-cluster edges of each disk pair should collapse into one rope.
 * Usage: {@code BundleShapeSpike <outDir> <suffix> [stiffness] [stepSize] [threshold] [softening] [smoothing]}.
 */
public class BundleShapeSpike {

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		String suffix = args[1];
		BundlingParameters.Builder b = BundlingParameters.builder();
		if (args.length > 2) b.stiffness(Double.parseDouble(args[2]));
		if (args.length > 3) b.stepSize(Double.parseDouble(args[3]));
		if (args.length > 4) b.compatibilityThreshold(Double.parseDouble(args[4]));
		if (args.length > 5) b.softening(Double.parseDouble(args[5]));
		if (args.length > 6) b.smoothing(Double.parseDouble(args[6]));
		BundlingParameters params = b.build();

		Random rnd = new Random(1);
		double[][] centers = { { 200, 200 }, { 1400, 300 }, { 700, 1300 } };
		double radius = 120;
		int perCluster = 40;
		int n = centers.length * perCluster;
		double[] nx = new double[n], ny = new double[n];
		int[] cluster = new int[n];
		for (int i = 0; i < n; i++) {
			int c = i / perCluster;
			double r = radius * Math.sqrt(rnd.nextDouble()), a = rnd.nextDouble() * 2 * Math.PI;
			nx[i] = centers[c][0] + r * Math.cos(a);
			ny[i] = centers[c][1] + r * Math.sin(a);
			cluster[i] = c;
		}
		int m = 300;
		double[] x0 = new double[m], y0 = new double[m], x1 = new double[m], y1 = new double[m];
		int[] bucket = new int[m];
		for (int e = 0; e < m; e++) {
			int s, t;
			do {
				s = rnd.nextInt(n);
				t = rnd.nextInt(n);
			} while (cluster[s] == cluster[t]);
			x0[e] = nx[s]; y0[e] = ny[s]; x1[e] = nx[t]; y1[e] = ny[t];
			bucket[e] = Math.min(cluster[s], cluster[t]) * 10 + Math.max(cluster[s], cluster[t]);
		}
		BundlingResult r = new ForceDirectedEdgeBundler(params).bundle(x0, y0, x1, y1, bucket, null);
		System.out.println(params);
		System.out.println(r + RenderSpike.stats(r, x0, y0, x1, y1));
		RenderSpike.render(new File(out, "shape_straight.png"), new double[][] { nx, ny }, x0, y0, x1, y1, null);
		RenderSpike.render(new File(out, "shape_" + suffix + ".png"), new double[][] { nx, ny }, x0, y0, x1, y1, r);
	}
}
