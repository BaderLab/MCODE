package org.cytoscape.mcode.internal.spike;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingParameters;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingResult;
import ca.utoronto.tdccbr.mcode.internal.bundling.ForceDirectedEdgeBundler;
import ca.utoronto.tdccbr.mcode.internal.bundling.Polyline;

/**
 * Times the production {@link ForceDirectedEdgeBundler} on the synthetic hairballs used in Phase 1,
 * so its cost can be compared with the throwaway {@link FdebSpike}. Run with
 * {@code java -cp target/test-classes:target/classes:<deps> org.cytoscape.mcode.internal.spike.EngineSpike}.
 */
public class EngineSpike {

	public static void main(String[] args) {
		System.out.println("cores=" + Runtime.getRuntime().availableProcessors());
		int[][] specs = { { 100, 30, 2000, 20_000 }, { 200, 40, 2000, 50_000 } };
		for (int[] sp : specs) {
			HairballGenerator.Graph g = HairballGenerator.generate(sp[0], sp[1], sp[2], 0.6, sp[3], 42);
			double[][] pos = HairballGenerator.clusterLayout(g, 7);
			List<Integer> idx = new ArrayList<>();
			for (int e = 0; e < g.edgeCount(); e++) {
				int a = g.clusterOf[g.edgeSource[e]], b = g.clusterOf[g.edgeTarget[e]];
				if (a < 0 || b < 0 || a != b)
					idx.add(e);
			}
			int m = idx.size();
			double[] x0 = new double[m], y0 = new double[m], x1 = new double[m], y1 = new double[m];
			int[] bucket = new int[m];
			for (int k = 0; k < m; k++) {
				int e = idx.get(k), s = g.edgeSource[e], t = g.edgeTarget[e];
				x0[k] = pos[0][s]; y0[k] = pos[1][s]; x1[k] = pos[0][t]; y1[k] = pos[1][t];
				int a = g.clusterOf[s] + 1, b = g.clusterOf[t] + 1;
				bucket[k] = Math.min(a, b) * (g.clusterCount + 1) + Math.max(a, b);
			}
			String base = String.format(Locale.ROOT, "%dn/%de inter=%d", g.nodeCount, g.edgeCount(), m);
			run(base + " bucketed cap100", x0, y0, x1, y1, bucket, BundlingParameters.defaults());
			run(base + " bucketed nocap ", x0, y0, x1, y1, bucket,
					BundlingParameters.builder().maxPartners(Integer.MAX_VALUE).build());
			if (m <= 25_000)
				run(base + " all-pairs cap100", x0, y0, x1, y1, null, BundlingParameters.defaults());
		}
	}

	static void run(String label, double[] x0, double[] y0, double[] x1, double[] y1, int[] bucket,
			BundlingParameters p) {
		System.gc();
		Runtime rt = Runtime.getRuntime();
		long mem0 = rt.totalMemory() - rt.freeMemory();
		long t0 = System.nanoTime();
		BundlingResult r = new ForceDirectedEdgeBundler(p).bundle(x0, y0, x1, y1, bucket, null);
		long total = (System.nanoTime() - t0) / 1_000_000;
		long mem1 = rt.totalMemory() - rt.freeMemory();
		double stretch = 0;
		for (int e = 0; e < r.edgeCount(); e++)
			stretch += Polyline.length(r.xs(e), r.ys(e)) / Math.max(1e-9, Math.hypot(x1[e] - x0[e], y1[e] - y0[e]));
		System.out.printf(Locale.ROOT, "%-40s total=%6d ms (compat %5d, sim %6d)  pairs=%9d  mem=%5d MB  mean stretch=%.3f%n",
				label, total, r.compatibilityMillis(), r.simulationMillis(), r.compatiblePairs(), (mem1 - mem0) >> 20,
				stretch / r.edgeCount());
	}
}
