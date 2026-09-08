package org.cytoscape.mcode.internal.spike;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.IntStream;

/**
 * Throwaway prototype of the FDEB inner loops (Holten &amp; van Wijk 2009), used only to measure
 * compatible-pair density and running time on synthetic hairballs. Not the production engine.
 * <p>
 * Run after {@code mvn test-compile} with
 * {@code java -cp target/test-classes:<deps> org.cytoscape.mcode.internal.spike.FdebSpike}.
 */
public class FdebSpike {

	// Paper defaults (coordinates are normalized to the unit square before simulating)
	static final double K = 0.1;
	static final double S0 = 0.04;
	static final int C = 6;
	static final int I0 = 50;
	static final double I_RATE = 2.0 / 3.0;

	final int n;
	final double[] x0, y0, x1, y1;
	final double[] len, midX, midY;
	final int[] bucket; // -1 = no bucket

	FdebSpike(double[] x0, double[] y0, double[] x1, double[] y1, int[] bucket) {
		n = x0.length;
		// normalize to unit square
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int i = 0; i < n; i++) {
			minX = Math.min(minX, Math.min(x0[i], x1[i]));
			maxX = Math.max(maxX, Math.max(x0[i], x1[i]));
			minY = Math.min(minY, Math.min(y0[i], y1[i]));
			maxY = Math.max(maxY, Math.max(y0[i], y1[i]));
		}
		double scale = 1.0 / Math.max(maxX - minX, maxY - minY);
		this.x0 = new double[n]; this.y0 = new double[n]; this.x1 = new double[n]; this.y1 = new double[n];
		len = new double[n]; midX = new double[n]; midY = new double[n];
		for (int i = 0; i < n; i++) {
			this.x0[i] = (x0[i] - minX) * scale; this.y0[i] = (y0[i] - minY) * scale;
			this.x1[i] = (x1[i] - minX) * scale; this.y1[i] = (y1[i] - minY) * scale;
			double dx = this.x1[i] - this.x0[i], dy = this.y1[i] - this.y0[i];
			len[i] = Math.max(Math.sqrt(dx * dx + dy * dy), 1e-9);
			midX[i] = (this.x0[i] + this.x1[i]) / 2;
			midY[i] = (this.y0[i] + this.y1[i]) / 2;
		}
		this.bucket = bucket;
	}

	// ---- compatibility measures -------------------------------------------------------------

	/** Signed cosine of the angle between edges i and j. */
	double cosAngle(int i, int j) {
		double dot = (x1[i] - x0[i]) * (x1[j] - x0[j]) + (y1[i] - y0[i]) * (y1[j] - y0[j]);
		return dot / (len[i] * len[j]);
	}

	double scaleCompat(int i, int j) {
		double lavg = (len[i] + len[j]) / 2;
		return 2.0 / (lavg / Math.min(len[i], len[j]) + Math.max(len[i], len[j]) / lavg);
	}

	double positionCompat(int i, int j) {
		double lavg = (len[i] + len[j]) / 2;
		double dx = midX[i] - midX[j], dy = midY[i] - midY[j];
		return lavg / (lavg + Math.sqrt(dx * dx + dy * dy));
	}

	/** Visibility of edge j from edge i: project j's endpoints onto i's line. */
	double visibility(int i, int j) {
		double ax = x0[i], ay = y0[i], bx = x1[i], by = y1[i];
		double vx = bx - ax, vy = by - ay, l2 = vx * vx + vy * vy;
		double t0 = ((x0[j] - ax) * vx + (y0[j] - ay) * vy) / l2;
		double t1 = ((x1[j] - ax) * vx + (y1[j] - ay) * vy) / l2;
		double i0x = ax + t0 * vx, i0y = ay + t0 * vy, i1x = ax + t1 * vx, i1y = ay + t1 * vy;
		double imx = (i0x + i1x) / 2, imy = (i0y + i1y) / 2;
		double dI = Math.hypot(i1x - i0x, i1y - i0y);
		double dM = Math.hypot(midX[i] - imx, midY[i] - imy);
		return dI < 1e-12 ? 0 : Math.max(1 - 2 * dM / dI, 0);
	}

	double compat(int i, int j) {
		double ca = Math.abs(cosAngle(i, j));
		if (ca < 1e-9) return 0;
		double c = ca * scaleCompat(i, j);
		c *= positionCompat(i, j);
		return c * Math.min(visibility(i, j), visibility(j, i));
	}

	// ---- compatibility lists ----------------------------------------------------------------

	/** Per edge, the compatible partner indices; negative encoding {@code ~j} marks antiparallel partners. */
	int[][] compatLists(double threshold, boolean bucketed) {
		return compatLists(threshold, bucketed, Integer.MAX_VALUE);
	}

	/** As above, but keeps at most {@code cap} partners per edge (the most compatible ones). */
	int[][] compatLists(double threshold, boolean bucketed, int cap) {
		int[][] lists = new int[n][];
		int[][] byBucket = null;
		Map<Integer, Integer> bucketIndex = new HashMap<>();
		if (bucketed) {
			Map<Integer, List<Integer>> groups = new HashMap<>();
			for (int i = 0; i < n; i++)
				groups.computeIfAbsent(bucket[i], k -> new ArrayList<>()).add(i);
			byBucket = new int[groups.size()][];
			int gi = 0;
			for (Map.Entry<Integer, List<Integer>> e : groups.entrySet()) {
				bucketIndex.put(e.getKey(), gi);
				byBucket[gi++] = e.getValue().stream().mapToInt(Integer::intValue).toArray();
			}
		}
		final int[][] members = byBucket;
		IntStream.range(0, n).parallel().forEach(i -> {
			int[] buf = new int[64];
			double[] score = new double[64];
			int cnt = 0;
			int[] candidates = bucketed ? members[bucketIndex.get(bucket[i])] : null;
			int m = bucketed ? candidates.length : n;
			for (int k = 0; k < m; k++) {
				int j = bucketed ? candidates[k] : k;
				if (j == i) continue;
				double c = compat(i, j);
				if (c < threshold) continue;
				int enc = cosAngle(i, j) >= 0 ? j : ~j;
				if (cnt < cap) {
					if (cnt == buf.length) { buf = Arrays.copyOf(buf, cnt * 2); score = Arrays.copyOf(score, cnt * 2); }
					buf[cnt] = enc; score[cnt++] = c;
				} else {
					int worst = 0;
					for (int q = 1; q < cnt; q++) if (score[q] < score[worst]) worst = q;
					if (c > score[worst]) { buf[worst] = enc; score[worst] = c; }
				}
			}
			lists[i] = Arrays.copyOf(buf, cnt);
		});
		return lists;
	}

	// ---- simulation -------------------------------------------------------------------------

	/** Runs the full refinement schedule; returns per-cycle milliseconds. */
	long[] simulate(int[][] lists) {
		int P = 1;
		double S = S0;
		double I = I0;
		double[][] px = new double[n][], py = new double[n][];
		for (int e = 0; e < n; e++) {
			px[e] = new double[] { x0[e], (x0[e] + x1[e]) / 2, x1[e] };
			py[e] = new double[] { y0[e], (y0[e] + y1[e]) / 2, y1[e] };
		}
		long[] cycleMs = new long[C];
		for (int cycle = 0; cycle < C; cycle++) {
			long t = System.nanoTime();
			final int fP = P;
			final double fS = S;
			for (int it = 0; it < (int) I; it++) {
				double[][] nx = new double[n][], ny = new double[n][];
				IntStream.range(0, n).parallel().forEach(e -> {
					double[] ex = px[e], ey = py[e];
					double[] ox = ex.clone(), oy = ey.clone();
					double kP = K / (len[e] * (fP + 1));
					int[] partners = lists[e];
					for (int k = 1; k <= fP; k++) {
						double fx = kP * ((ex[k - 1] - ex[k]) + (ex[k + 1] - ex[k]));
						double fy = kP * ((ey[k - 1] - ey[k]) + (ey[k + 1] - ey[k]));
						for (int p : partners) {
							int j = p >= 0 ? p : ~p;
							int kk = p >= 0 ? k : fP + 1 - k;
							double dx = px[j][kk] - ex[k], dy = py[j][kk] - ey[k];
							double d = Math.sqrt(dx * dx + dy * dy);
							if (d > 1e-9) { fx += dx / d; fy += dy / d; }
						}
						ox[k] = ex[k] + fS * fx;
						oy[k] = ey[k] + fS * fy;
					}
					nx[e] = ox; ny[e] = oy;
				});
				System.arraycopy(nx, 0, px, 0, n);
				System.arraycopy(ny, 0, py, 0, n);
			}
			cycleMs[cycle] = (System.nanoTime() - t) / 1_000_000;
			// prepare next cycle: double subdivision points by uniform resampling along the polyline
			P *= 2;
			S /= 2;
			I *= I_RATE;
			for (int e = 0; e < n; e++) {
				double[][] r = resample(px[e], py[e], P);
				px[e] = r[0]; py[e] = r[1];
			}
		}
		return cycleMs;
	}

	static double[][] resample(double[] xs, double[] ys, int interior) {
		int m = xs.length;
		double[] cum = new double[m];
		for (int k = 1; k < m; k++)
			cum[k] = cum[k - 1] + Math.hypot(xs[k] - xs[k - 1], ys[k] - ys[k - 1]);
		double total = cum[m - 1];
		double[] rx = new double[interior + 2], ry = new double[interior + 2];
		rx[0] = xs[0]; ry[0] = ys[0]; rx[interior + 1] = xs[m - 1]; ry[interior + 1] = ys[m - 1];
		int seg = 1;
		for (int k = 1; k <= interior; k++) {
			double target = total * k / (interior + 1);
			while (seg < m - 1 && cum[seg] < target) seg++;
			double segLen = cum[seg] - cum[seg - 1];
			double t = segLen < 1e-12 ? 0 : (target - cum[seg - 1]) / segLen;
			rx[k] = xs[seg - 1] + t * (xs[seg] - xs[seg - 1]);
			ry[k] = ys[seg - 1] + t * (ys[seg] - ys[seg - 1]);
		}
		return new double[][] { rx, ry };
	}

	// ---- driver -----------------------------------------------------------------------------

	static FdebSpike interClusterEdges(HairballGenerator.Graph g, double[][] pos) {
		List<Integer> idx = new ArrayList<>();
		for (int e = 0; e < g.edgeCount(); e++) {
			int a = g.clusterOf[g.edgeSource[e]], b = g.clusterOf[g.edgeTarget[e]];
			if (a < 0 || b < 0 || a != b) idx.add(e);
		}
		int m = idx.size();
		double[] x0 = new double[m], y0 = new double[m], x1 = new double[m], y1 = new double[m];
		int[] bucket = new int[m];
		for (int k = 0; k < m; k++) {
			int e = idx.get(k);
			int s = g.edgeSource[e], t = g.edgeTarget[e];
			x0[k] = pos[0][s]; y0[k] = pos[1][s]; x1[k] = pos[0][t]; y1[k] = pos[1][t];
			int a = g.clusterOf[s], b = g.clusterOf[t];
			int lo = Math.min(a, b) + 1, hi = Math.max(a, b) + 1; // shift so -1 becomes 0
			bucket[k] = lo * (g.clusterCount + 1) + hi;
		}
		return new FdebSpike(x0, y0, x1, y1, bucket);
	}

	static void run(String label, FdebSpike fdeb, double threshold, boolean bucketed) {
		run(label, fdeb, threshold, bucketed, Integer.MAX_VALUE);
	}

	static void run(String label, FdebSpike fdeb, double threshold, boolean bucketed, int cap) {
		System.gc();
		long mem0 = used();
		long t0 = System.nanoTime();
		int[][] lists = fdeb.compatLists(threshold, bucketed, cap);
		long compatMs = (System.nanoTime() - t0) / 1_000_000;
		LongAdder pairs = new LongAdder();
		int maxDeg = 0;
		for (int[] l : lists) { pairs.add(l.length); maxDeg = Math.max(maxDeg, l.length); }
		long directed = pairs.sum();
		long allPairs = (long) fdeb.n * (fdeb.n - 1);
		long mem1 = used();
		long[] cycles = fdeb.simulate(lists);
		long simMs = Arrays.stream(cycles).sum();
		System.out.printf(Locale.ROOT,
				"%-34s edges=%6d thr=%.2f %-16s compat=%6d ms  pairs=%9d (%.2f%% of all, avg %.0f/edge, max %d)  lists=%4d MB  sim=%6d ms %s%n",
				label, fdeb.n, threshold, (bucketed ? "bucketed" : "all-pairs") + (cap < Integer.MAX_VALUE ? " cap" + cap : ""),
				compatMs, directed / 2,
				100.0 * directed / allPairs, (double) directed / fdeb.n, maxDeg, (mem1 - mem0) >> 20, simMs,
				Arrays.toString(cycles));
	}

	static long used() {
		Runtime r = Runtime.getRuntime();
		return r.totalMemory() - r.freeMemory();
	}

	public static void main(String[] args) {
		System.out.println("cores=" + Runtime.getRuntime().availableProcessors() + " maxHeap="
				+ (Runtime.getRuntime().maxMemory() >> 20) + " MB");
		// clusters x size, unclustered, pIn, inter edges
		int[][] specs = {
				{ 30, 20, 400, 6_000 },     // ~1k nodes / ~10k edges
				{ 100, 30, 2000, 10_000 },  // 5k nodes, 10k inter
				{ 100, 30, 2000, 20_000 },  // 5k nodes, 20k inter
				{ 200, 40, 2000, 50_000 },  // 10k nodes, 50k inter
		};
		double[] pIn = { 0.7, 0.6, 0.6, 0.6 };
		for (int s = 0; s < specs.length; s++) {
			int[] sp = specs[s];
			HairballGenerator.Graph g = HairballGenerator.generate(sp[0], sp[1], sp[2], pIn[s], sp[3], 42);
			String base = String.format(Locale.ROOT, "%dn/%de(inter %d)", g.nodeCount, g.edgeCount(),
					g.interClusterEdgeCount());
			double[][] clusterPos = HairballGenerator.clusterLayout(g, 7);
			FdebSpike clustered = interClusterEdges(g, clusterPos);
			run(base + " cluster-layout", clustered, 0.6, false);
			run(base + " cluster-layout", clustered, 0.6, true);
			if (s < 3) {
				FdebSpike random = interClusterEdges(g, HairballGenerator.randomLayout(g, 3000, 7));
				run(base + " random-layout", random, 0.6, false);
			}
			if (s == 1) {
				run(base + " cluster-layout", clustered, 0.3, false);
				run(base + " cluster-layout", clustered, 0.3, true);
			}
		}
	}
}
