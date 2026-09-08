package ca.utoronto.tdccbr.mcode.internal.bundling;

import java.util.stream.IntStream;

/**
 * Force-directed edge bundling after Holten and van Wijk, "Force-Directed Edge Bundling for Graph
 * Visualization", EuroVis 2009, with two departures that make it robust on large networks:
 * <ul>
 * <li>The attraction between compatible edges is normalized. Each subdivision point moves a fraction
 * {@code stepSize} of the way toward the compatibility-weighted (and distance-weighted) centroid of
 * the corresponding points on its partner edges, instead of summing absolute forces. This makes the
 * step size independent of the coordinate scale and of the number of partners, so the paper's
 * schedule (S0 = 0.04 halving every cycle) is stable without per-network tuning.</li>
 * <li>Each edge keeps at most {@code maxPartners} partners (the most compatible ones), and when
 * bucket ids are supplied only edges in the same bucket interact. Both bound time and memory on
 * hairballs; see {@code docs/cluster-layout-plan.md}.</li>
 * </ul>
 * Everything else follows the paper: zero-length springs between consecutive subdivision points with
 * kP = K / (|P| * segments) (the spring step is clamped so a point never overshoots the midpoint of
 * its neighbours, which keeps very short edges stable), the four compatibility measures with a threshold, a fixed number of
 * cycles in which the subdivision count doubles, the step size halves and the iteration count decays
 * by 2/3, antiparallel edges paired by mirrored point index, an optional inverse-square model, and
 * optional Gaussian smoothing of the result.
 * <p>
 * The class has no Cytoscape dependency. It is thread-safe and stateless apart from its parameters;
 * the computation is parallelized over edges with deterministic results.
 */
public final class ForceDirectedEdgeBundler {

	/** Edges shorter than this fraction of the extent are treated as points and left straight. */
	private static final double MIN_LENGTH = 1e-9;
	/** Fraction of the progress range spent on the compatibility pass. */
	private static final double COMPAT_PROGRESS = 0.2;

	private final BundlingParameters params;

	public ForceDirectedEdgeBundler() {
		this(BundlingParameters.defaults());
	}

	public ForceDirectedEdgeBundler(BundlingParameters params) {
		if (params == null)
			throw new IllegalArgumentException("params must not be null");
		this.params = params;
	}

	public BundlingParameters getParameters() {
		return params;
	}

	/**
	 * Bundles straight edges given by their end points.
	 *
	 * @param x0 source x per edge
	 * @param y0 source y per edge
	 * @param x1 target x per edge
	 * @param y1 target y per edge
	 * @param buckets optional bucket id per edge; only edges in the same bucket interact. Pass null
	 *        to let every edge interact with every other edge.
	 * @param progress progress and cancellation hook, or null
	 * @return polylines in the input coordinate system, one per edge
	 */
	public BundlingResult bundle(double[] x0, double[] y0, double[] x1, double[] y1, int[] buckets,
			BundlingProgress progress) {
		if (x0 == null || y0 == null || x1 == null || y1 == null)
			throw new IllegalArgumentException("coordinate arrays must not be null");
		int n = x0.length;
		if (y0.length != n || x1.length != n || y1.length != n)
			throw new IllegalArgumentException("coordinate arrays must have the same length");
		if (buckets != null && buckets.length != n)
			throw new IllegalArgumentException("buckets must have one entry per edge");
		if (progress == null)
			progress = BundlingProgress.NONE;

		// --- normalize to the unit square ------------------------------------------------------
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			minX = Math.min(minX, Math.min(x0[i], x1[i]));
			maxX = Math.max(maxX, Math.max(x0[i], x1[i]));
			minY = Math.min(minY, Math.min(y0[i], y1[i]));
			maxY = Math.max(maxY, Math.max(y0[i], y1[i]));
		}
		double extent = Math.max(maxX - minX, maxY - minY);
		if (n == 0 || !(extent > 0) || Double.isNaN(extent)) // nothing, or all points coincide
			return straight(x0, y0, x1, y1, false, 0, 0);
		double scale = 1.0 / extent;

		double[] nx0 = new double[n], ny0 = new double[n], nx1 = new double[n], ny1 = new double[n];
		double[] len = new double[n];
		boolean[] active = new boolean[n];
		for (int i = 0; i < n; i++) {
			nx0[i] = (x0[i] - minX) * scale;
			ny0[i] = (y0[i] - minY) * scale;
			nx1[i] = (x1[i] - minX) * scale;
			ny1[i] = (y1[i] - minY) * scale;
			len[i] = Math.hypot(nx1[i] - nx0[i], ny1[i] - ny0[i]);
			active[i] = len[i] > MIN_LENGTH;
		}

		// --- compatibility -----------------------------------------------------------------------
		long t0 = System.nanoTime();
		progress.report(0, "Computing edge compatibility");
		CompatibilityLists lists = CompatibilityLists.compute(nx0, ny0, nx1, ny1, active, buckets,
				params.compatibilityThreshold(), params.maxPartners(), progress, 0, COMPAT_PROGRESS);
		long compatMs = (System.nanoTime() - t0) / 1_000_000;
		if (lists == null)
			return straight(x0, y0, x1, y1, true, 0, compatMs);

		// --- simulation --------------------------------------------------------------------------
		t0 = System.nanoTime();
		int P = params.subdivisions();
		double S = params.stepSize();
		double I = params.iterations();
		int totalIterations = params.totalIterations();
		int doneIterations = 0;

		double[][] px = new double[n][], py = new double[n][];
		for (int e = 0; e < n; e++) {
			double[][] r = Polyline.resample(new double[] { nx0[e], nx1[e] }, new double[] { ny0[e], ny1[e] }, P);
			px[e] = r[0];
			py[e] = r[1];
		}
		double[][] qx = new double[n][], qy = new double[n][]; // Jacobi back buffers
		for (int e = 0; e < n; e++) {
			qx[e] = px[e].clone();
			qy[e] = py[e].clone();
		}

		boolean cancelled = false;
		cycles: for (int cycle = 0; cycle < params.cycles(); cycle++) {
			int iters = Math.max(1, (int) I);
			for (int it = 0; it < iters; it++) {
				if (progress.isCancelled()) {
					cancelled = true;
					break cycles;
				}
				step(px, py, qx, qy, len, active, lists, P, S);
				// swap buffers
				double[][] tx = px; px = qx; qx = tx;
				double[][] ty = py; py = qy; qy = ty;

				doneIterations++;
				progress.report(COMPAT_PROGRESS + (1 - COMPAT_PROGRESS) * doneIterations / totalIterations,
						"Bundling edges: cycle " + (cycle + 1) + "/" + params.cycles() + ", iteration " + (it + 1)
								+ "/" + iters);
			}
			if (cycle == params.cycles() - 1)
				break;
			// next cycle: more subdivision points, smaller steps, fewer iterations
			P *= params.subdivisionRate();
			S /= 2;
			I *= params.iterationDecay();
			for (int e = 0; e < n; e++) {
				double[][] r = Polyline.resample(px[e], py[e], P);
				px[e] = r[0];
				py[e] = r[1];
				qx[e] = r[0].clone();
				qy[e] = r[1].clone();
			}
		}
		long simMs = (System.nanoTime() - t0) / 1_000_000;

		// --- smoothing and mapping back ------------------------------------------------------
		double[][] outX = new double[n][], outY = new double[n][];
		for (int e = 0; e < n; e++) {
			double[] ex = px[e], ey = py[e];
			if (params.smoothing() > 0 && active[e]) {
				double[][] s = Polyline.smooth(ex, ey, params.smoothing());
				ex = s[0];
				ey = s[1];
			}
			double[] ox = new double[ex.length], oy = new double[ey.length];
			for (int k = 0; k < ex.length; k++) {
				ox[k] = ex[k] / scale + minX;
				oy[k] = ey[k] / scale + minY;
			}
			// keep the original end points bit-exact
			ox[0] = x0[e]; oy[0] = y0[e];
			ox[ox.length - 1] = x1[e]; oy[oy.length - 1] = y1[e];
			outX[e] = ox;
			outY[e] = oy;
		}
		progress.report(1, cancelled ? "Bundling cancelled" : "Bundling done");
		return new BundlingResult(outX, outY, cancelled, lists.pairCount(), compatMs, simMs);
	}

	/**
	 * One simulation iteration: reads positions from (px, py), writes the new positions to (qx, qy).
	 * Jacobi-style: all edges see the same positions, so the result is independent of scheduling.
	 */
	private void step(double[][] px, double[][] py, double[][] qx, double[][] qy, double[] len, boolean[] active,
			CompatibilityLists lists, int P, double S) {
		final double K = params.stiffness();
		final boolean inverseSquare = params.inverseSquare();
		final double h = params.softening();
		final int last = P + 1;

		IntStream.range(0, px.length).parallel().forEach(e -> {
			double[] ex = px[e], ey = py[e], ox = qx[e], oy = qy[e];
			if (!active[e]) {
				System.arraycopy(ex, 0, ox, 0, ex.length);
				System.arraycopy(ey, 0, oy, 0, ey.length);
				return;
			}
			// Spring step toward the midpoint of the two neighbours: 2 * S * kP with kP = K / (|P| * segments).
			// Clamped to 1 so that very short edges (huge kP) cannot overshoot and diverge.
			double springStep = Math.min(2 * S * K / (len[e] * (P + 1)), 1.0);
			int[] partners = lists.partners[e];
			float[] scores = lists.scores[e];

			ox[0] = ex[0]; oy[0] = ey[0];
			ox[last] = ex[last]; oy[last] = ey[last];

			for (int k = 1; k <= P; k++) {
				double x = ex[k], y = ey[k];
				// spring: move toward the midpoint of the two neighbours
				double sx = springStep * ((ex[k - 1] + ex[k + 1]) / 2 - x);
				double sy = springStep * ((ey[k - 1] + ey[k + 1]) / 2 - y);

				// normalized attraction toward the corresponding points of compatible edges
				double ax = 0, ay = 0, wsum = 0;
				for (int q = 0; q < partners.length; q++) {
					int p = partners[q];
					int j = p >= 0 ? p : ~p;
					int kk = p >= 0 ? k : last - k;
					double dx = px[j][kk] - x, dy = py[j][kk] - y;
					double d2 = dx * dx + dy * dy;
					double w = inverseSquare ? 1 / (d2 + h * h) : 1 / (Math.sqrt(d2) + h);
					wsum += w;
					w *= scores[q];
					ax += w * dx;
					ay += w * dy;
				}
				double fx = 0, fy = 0;
				if (wsum > 0) {
					fx = ax / wsum;
					fy = ay / wsum;
				}
				ox[k] = x + sx + S * fx;
				oy[k] = y + sy + S * fy;
			}
		});
	}

	/** Result with every edge left as a straight segment (two points). */
	private static BundlingResult straight(double[] x0, double[] y0, double[] x1, double[] y1, boolean cancelled,
			long pairs, long compatMs) {
		int n = x0.length;
		double[][] xs = new double[n][], ys = new double[n][];
		for (int e = 0; e < n; e++) {
			xs[e] = new double[] { x0[e], x1[e] };
			ys[e] = new double[] { y0[e], y1[e] };
		}
		return new BundlingResult(xs, ys, cancelled, pairs, compatMs, 0);
	}
}
