package ca.utoronto.tdccbr.mcode.internal.bundling;

/**
 * The four edge compatibility measures of Holten and van Wijk (2009), section 3.2, on straight
 * edges P = (px0, py0)-(px1, py1) and Q = (qx0, qy0)-(qx1, qy1). All measures are in [0, 1].
 */
public final class EdgeCompatibility {

	private static final double EPS = 1e-12;

	private EdgeCompatibility() {
	}

	/** Cosine of the angle between the two edge vectors, with sign; NaN-safe (0 for zero-length edges). */
	public static double signedCosine(double px0, double py0, double px1, double py1, double qx0, double qy0,
			double qx1, double qy1) {
		double pdx = px1 - px0, pdy = py1 - py0, qdx = qx1 - qx0, qdy = qy1 - qy0;
		double lp = Math.sqrt(pdx * pdx + pdy * pdy), lq = Math.sqrt(qdx * qdx + qdy * qdy);
		if (lp < EPS || lq < EPS)
			return 0;
		double c = (pdx * qdx + pdy * qdy) / (lp * lq);
		return Math.max(-1, Math.min(1, c));
	}

	/** Angle compatibility Ca = |cos(alpha)|: 1 for parallel edges, 0 for perpendicular ones. */
	public static double angle(double px0, double py0, double px1, double py1, double qx0, double qy0, double qx1,
			double qy1) {
		return Math.abs(signedCosine(px0, py0, px1, py1, qx0, qy0, qx1, qy1));
	}

	/**
	 * Scale compatibility Cs: 1 for equal lengths, approaching 0 as the length ratio grows.
	 * Uses {@code 2 / (lavg / min + max / lavg)}; the paper's printed formula has a typo.
	 */
	public static double scale(double lengthP, double lengthQ) {
		if (lengthP < EPS || lengthQ < EPS)
			return 0;
		double lavg = (lengthP + lengthQ) / 2;
		return 2.0 / (lavg / Math.min(lengthP, lengthQ) + Math.max(lengthP, lengthQ) / lavg);
	}

	/** Position compatibility Cp = lavg / (lavg + |Pm - Qm|), using the edge midpoints. */
	public static double position(double lengthP, double lengthQ, double pmx, double pmy, double qmx, double qmy) {
		double lavg = (lengthP + lengthQ) / 2;
		if (lavg < EPS)
			return 0;
		double dx = pmx - qmx, dy = pmy - qmy;
		return lavg / (lavg + Math.sqrt(dx * dx + dy * dy));
	}

	/**
	 * Visibility V(P, Q) of Q as seen from P: project Q's end points onto the line through P, take
	 * the midpoint Im of the two projections I0, I1 and return {@code max(1 - 2 |Pm - Im| / |I0 - I1|, 0)}.
	 */
	public static double visibility(double px0, double py0, double px1, double py1, double qx0, double qy0,
			double qx1, double qy1) {
		double vx = px1 - px0, vy = py1 - py0;
		double l2 = vx * vx + vy * vy;
		if (l2 < EPS)
			return 0;
		double t0 = ((qx0 - px0) * vx + (qy0 - py0) * vy) / l2;
		double t1 = ((qx1 - px0) * vx + (qy1 - py0) * vy) / l2;
		double i0x = px0 + t0 * vx, i0y = py0 + t0 * vy;
		double i1x = px0 + t1 * vx, i1y = py0 + t1 * vy;
		double imx = (i0x + i1x) / 2, imy = (i0y + i1y) / 2;
		double pmx = (px0 + px1) / 2, pmy = (py0 + py1) / 2;
		double dI = Math.hypot(i1x - i0x, i1y - i0y);
		if (dI < EPS)
			return 0;
		double dM = Math.hypot(pmx - imx, pmy - imy);
		return Math.max(1 - 2 * dM / dI, 0);
	}

	/** Visibility compatibility Cv = min(V(P, Q), V(Q, P)). */
	public static double visibilityCompatibility(double px0, double py0, double px1, double py1, double qx0,
			double qy0, double qx1, double qy1) {
		return Math.min(visibility(px0, py0, px1, py1, qx0, qy0, qx1, qy1),
				visibility(qx0, qy0, qx1, qy1, px0, py0, px1, py1));
	}

	/**
	 * Total compatibility Ce = Ca * Cs * Cp * Cv. Returns 0 as soon as the running product can no
	 * longer reach {@code threshold} (each factor is at most 1), which prunes most pairs cheaply.
	 */
	public static double total(double px0, double py0, double px1, double py1, double qx0, double qy0, double qx1,
			double qy1, double threshold) {
		double c = angle(px0, py0, px1, py1, qx0, qy0, qx1, qy1);
		if (c < threshold)
			return 0;
		double lp = Math.hypot(px1 - px0, py1 - py0), lq = Math.hypot(qx1 - qx0, qy1 - qy0);
		c *= scale(lp, lq);
		if (c < threshold)
			return 0;
		c *= position(lp, lq, (px0 + px1) / 2, (py0 + py1) / 2, (qx0 + qx1) / 2, (qy0 + qy1) / 2);
		if (c < threshold)
			return 0;
		c *= visibilityCompatibility(px0, py0, px1, py1, qx0, qy0, qx1, qy1);
		return c < threshold ? 0 : c;
	}
}
