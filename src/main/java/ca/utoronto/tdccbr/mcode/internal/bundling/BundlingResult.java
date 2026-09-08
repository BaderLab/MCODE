package ca.utoronto.tdccbr.mcode.internal.bundling;

/**
 * Output of {@link ForceDirectedEdgeBundler#bundle}: one polyline per input edge, in the input's
 * coordinate system. Each polyline starts at the edge's source point and ends at its target point.
 */
public final class BundlingResult {

	private final double[][] xs;
	private final double[][] ys;
	private final boolean cancelled;
	private final long compatiblePairs;
	private final long compatibilityMillis;
	private final long simulationMillis;

	BundlingResult(double[][] xs, double[][] ys, boolean cancelled, long compatiblePairs, long compatibilityMillis,
			long simulationMillis) {
		this.xs = xs;
		this.ys = ys;
		this.cancelled = cancelled;
		this.compatiblePairs = compatiblePairs;
		this.compatibilityMillis = compatibilityMillis;
		this.simulationMillis = simulationMillis;
	}

	public int edgeCount() {
		return xs.length;
	}

	/** X coordinates of edge {@code e}, including both end points. The array is owned by the result. */
	public double[] xs(int e) {
		return xs[e];
	}

	/** Y coordinates of edge {@code e}, including both end points. The array is owned by the result. */
	public double[] ys(int e) {
		return ys[e];
	}

	/** Number of points of edge {@code e}, including both end points. */
	public int pointCount(int e) {
		return xs[e].length;
	}

	/**
	 * Polyline of edge {@code e} resampled to {@code interior} uniformly spaced interior points,
	 * for example to produce a fixed number of edge handles. Returns {@code {xs, ys}}.
	 */
	public double[][] resampled(int e, int interior) {
		return Polyline.resample(xs[e], ys[e], interior);
	}

	/** True when the computation was cancelled; the polylines then hold the last completed state. */
	public boolean isCancelled() {
		return cancelled;
	}

	/** Number of (unordered) compatible edge pairs used by the simulation. */
	public long compatiblePairs() {
		return compatiblePairs;
	}

	public long compatibilityMillis() {
		return compatibilityMillis;
	}

	public long simulationMillis() {
		return simulationMillis;
	}

	@Override
	public String toString() {
		return "BundlingResult[edges=" + xs.length + ", compatiblePairs=" + compatiblePairs + ", compatibility="
				+ compatibilityMillis + " ms, simulation=" + simulationMillis + " ms" + (cancelled ? ", cancelled" : "")
				+ "]";
	}
}
