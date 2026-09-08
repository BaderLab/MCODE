package ca.utoronto.tdccbr.mcode.internal.bundling;

/**
 * Small utilities on polylines given as parallel x and y arrays whose first and last points are the
 * fixed end points.
 */
public final class Polyline {

	private Polyline() {
	}

	/**
	 * Resamples the polyline to {@code interior} uniformly spaced (by arc length) interior points.
	 * End points are preserved exactly. Returns {@code {xs, ys}} of length {@code interior + 2}.
	 */
	public static double[][] resample(double[] xs, double[] ys, int interior) {
		int m = xs.length;
		double[] rx = new double[interior + 2], ry = new double[interior + 2];
		rx[0] = xs[0];
		ry[0] = ys[0];
		rx[interior + 1] = xs[m - 1];
		ry[interior + 1] = ys[m - 1];
		if (interior == 0)
			return new double[][] { rx, ry };

		double[] cum = new double[m];
		for (int k = 1; k < m; k++)
			cum[k] = cum[k - 1] + Math.hypot(xs[k] - xs[k - 1], ys[k] - ys[k - 1]);
		double total = cum[m - 1];

		if (total <= 0) { // degenerate: all points coincide
			for (int k = 1; k <= interior; k++) {
				rx[k] = xs[0];
				ry[k] = ys[0];
			}
			return new double[][] { rx, ry };
		}

		int seg = 1;
		for (int k = 1; k <= interior; k++) {
			double target = total * k / (interior + 1);
			while (seg < m - 1 && cum[seg] < target)
				seg++;
			double segLen = cum[seg] - cum[seg - 1];
			double t = segLen <= 0 ? 0 : (target - cum[seg - 1]) / segLen;
			rx[k] = xs[seg - 1] + t * (xs[seg] - xs[seg - 1]);
			ry[k] = ys[seg - 1] + t * (ys[seg] - ys[seg - 1]);
		}
		return new double[][] { rx, ry };
	}

	/**
	 * Smooths the interior points with a Gaussian kernel. {@code amount} in [0, 1] scales the kernel
	 * radius from 0 to half the number of interior points, so 1 is the maximum smoothing that still
	 * leaves a curve. End points are fixed and act as anchors for the kernel at the ends.
	 * Returns {@code {xs, ys}} (new arrays).
	 */
	public static double[][] smooth(double[] xs, double[] ys, double amount) {
		int n = xs.length;
		int interior = n - 2;
		int radius = (int) Math.round(amount * interior / 2.0);
		if (interior <= 0 || radius < 1)
			return new double[][] { xs.clone(), ys.clone() };

		double sigma = radius / 2.0;
		double[] w = new double[radius + 1];
		for (int d = 0; d <= radius; d++)
			w[d] = Math.exp(-(d * d) / (2 * sigma * sigma));

		double[] rx = xs.clone(), ry = ys.clone();
		for (int k = 1; k <= interior; k++) {
			double sx = 0, sy = 0, sw = 0;
			for (int d = -radius; d <= radius; d++) {
				int idx = Math.max(0, Math.min(n - 1, k + d));
				double wt = w[Math.abs(d)];
				sx += wt * xs[idx];
				sy += wt * ys[idx];
				sw += wt;
			}
			rx[k] = sx / sw;
			ry[k] = sy / sw;
		}
		return new double[][] { rx, ry };
	}

	/** Total length of the polyline. */
	public static double length(double[] xs, double[] ys) {
		double len = 0;
		for (int k = 1; k < xs.length; k++)
			len += Math.hypot(xs[k] - xs[k - 1], ys[k] - ys[k - 1]);
		return len;
	}
}
