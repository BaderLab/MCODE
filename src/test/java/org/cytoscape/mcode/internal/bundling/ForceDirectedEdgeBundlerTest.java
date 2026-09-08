package org.cytoscape.mcode.internal.bundling;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingParameters;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingProgress;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingResult;
import ca.utoronto.tdccbr.mcode.internal.bundling.ForceDirectedEdgeBundler;
import ca.utoronto.tdccbr.mcode.internal.bundling.Polyline;

public class ForceDirectedEdgeBundlerTest {

	private static final double D = 1e-9;

	private static BundlingResult bundle(BundlingParameters p, double[][] edges, int[] buckets) {
		int n = edges.length;
		double[] x0 = new double[n], y0 = new double[n], x1 = new double[n], y1 = new double[n];
		for (int i = 0; i < n; i++) {
			x0[i] = edges[i][0];
			y0[i] = edges[i][1];
			x1[i] = edges[i][2];
			y1[i] = edges[i][3];
		}
		return new ForceDirectedEdgeBundler(p).bundle(x0, y0, x1, y1, buckets, null);
	}

	/** Distance from the middle point of edge a to the nearest point of edge b. */
	private static double midDistance(BundlingResult r, int a, int b) {
		double[] ax = r.xs(a), ay = r.ys(a), bx = r.xs(b), by = r.ys(b);
		int ma = ax.length / 2;
		double best = Double.POSITIVE_INFINITY;
		for (int k = 0; k < bx.length; k++)
			best = Math.min(best, Math.hypot(ax[ma] - bx[k], ay[ma] - by[k]));
		return best;
	}

	@Test
	public void twoParallelEdgesAreDrawnTogetherAndEndPointsStayFixed() {
		double[][] edges = { { 0, 0, 100, 0 }, { 0, 10, 100, 10 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);

		assertEquals(2, r.edgeCount());
		assertEquals(BundlingParameters.defaults().finalSubdivisions() + 2, r.pointCount(0));
		assertFalse(r.isCancelled());
		assertEquals(1, r.compatiblePairs());

		for (int e = 0; e < 2; e++) {
			assertEquals(edges[e][0], r.xs(e)[0], D);
			assertEquals(edges[e][1], r.ys(e)[0], D);
			assertEquals(edges[e][2], r.xs(e)[r.pointCount(e) - 1], D);
			assertEquals(edges[e][3], r.ys(e)[r.pointCount(e) - 1], D);
		}
		double mid = midDistance(r, 0, 1);
		assertTrue("midpoints should be pulled together, distance " + mid, mid < 2.0);
		// bundled toward the middle, symmetric
		assertEquals(5.0, r.ys(0)[r.pointCount(0) / 2], 1.0);
		assertEquals(5.0, r.ys(1)[r.pointCount(1) / 2], 1.0);
	}

	@Test
	public void antiparallelEdgesBundleToo() {
		double[][] edges = { { 0, 0, 100, 0 }, { 100, 10, 0, 10 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		assertEquals(1, r.compatiblePairs());
		assertTrue(midDistance(r, 0, 1) < 2.0);
		// the point of edge 1 near x = 25 should meet the point of edge 0 near x = 25, not x = 75
		int n = r.pointCount(0);
		int quarter = n / 4;
		double x0 = r.xs(0)[quarter], x1 = r.xs(1)[n - 1 - quarter];
		assertEquals(x0, x1, 3.0);
	}

	@Test
	public void perpendicularEdgesDoNotInteractAndStayStraight() {
		double[][] edges = { { 0, 0, 100, 0 }, { 50, -50, 50, 50 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		assertEquals(0, r.compatiblePairs());
		for (int e = 0; e < 2; e++)
			for (int k = 0; k < r.pointCount(e); k++) {
				double t = k / (double) (r.pointCount(e) - 1);
				assertEquals(edges[e][0] + t * (edges[e][2] - edges[e][0]), r.xs(e)[k], 1e-6);
				assertEquals(edges[e][1] + t * (edges[e][3] - edges[e][1]), r.ys(e)[k], 1e-6);
			}
	}

	@Test
	public void bucketsPreventInteractionAcrossBuckets() {
		double[][] edges = { { 0, 0, 100, 0 }, { 0, 10, 100, 10 } };
		BundlingResult apart = bundle(BundlingParameters.defaults(), edges, new int[] { 1, 2 });
		assertEquals(0, apart.compatiblePairs());
		assertEquals(10.0, midDistance(apart, 0, 1), 1e-6);

		BundlingResult together = bundle(BundlingParameters.defaults(), edges, new int[] { 7, 7 });
		assertEquals(1, together.compatiblePairs());
		assertTrue(midDistance(together, 0, 1) < 2.0);
	}

	@Test
	public void maxPartnersKeepsTheMostCompatibleOnes() {
		// edge 0 has two candidates: edge 1 (very close) and edge 2 (farther away)
		double[][] edges = { { 0, 0, 100, 0 }, { 0, 2, 100, 2 }, { 0, 30, 100, 30 } };
		BundlingParameters p = BundlingParameters.builder().maxPartners(1).compatibilityThreshold(0.3).build();
		BundlingResult r = bundle(p, edges, null);
		// every edge keeps exactly one partner: 0<->1 (best for both) and 2->1 (closer than 0)
		assertEquals(3 / 2, r.compatiblePairs());
		assertTrue(midDistance(r, 0, 1) < midDistance(r, 0, 2));
	}

	@Test
	public void zeroLengthEdgesAndSingleEdgeAreHandled() {
		double[][] edges = { { 5, 5, 5, 5 }, { 0, 0, 100, 0 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		assertEquals(0, r.compatiblePairs());
		for (int k = 0; k < r.pointCount(0); k++) {
			assertEquals(5, r.xs(0)[k], D);
			assertEquals(5, r.ys(0)[k], D);
		}
		BundlingResult single = bundle(BundlingParameters.defaults(), new double[][] { { 0, 0, 10, 10 } }, null);
		assertEquals(1, single.edgeCount());
		assertEquals(10, single.xs(0)[single.pointCount(0) - 1], D);
	}

	@Test
	public void emptyAndDegenerateInputsReturnStraightResults() {
		BundlingResult empty = new ForceDirectedEdgeBundler().bundle(new double[0], new double[0], new double[0],
				new double[0], null, null);
		assertEquals(0, empty.edgeCount());
		BundlingResult allSame = bundle(BundlingParameters.defaults(), new double[][] { { 1, 1, 1, 1 }, { 1, 1, 1, 1 } },
				null);
		assertEquals(2, allSame.edgeCount());
		assertEquals(2, allSame.pointCount(0));
	}

	@Test
	public void resultIsDeterministic() {
		double[][] edges = randomEdges(300, 1);
		BundlingResult a = bundle(BundlingParameters.defaults(), edges, null);
		BundlingResult b = bundle(BundlingParameters.defaults(), edges, null);
		for (int e = 0; e < a.edgeCount(); e++) {
			assertArrayEquals(a.xs(e), b.xs(e), 0.0);
			assertArrayEquals(a.ys(e), b.ys(e), 0.0);
		}
	}

	@Test
	public void simulationIsStableOnARandomHairball() {
		double[][] edges = randomEdges(1000, 2);
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		assertTrue(r.compatiblePairs() > 0);
		for (int e = 0; e < r.edgeCount(); e++) {
			double straight = Math.hypot(edges[e][2] - edges[e][0], edges[e][3] - edges[e][1]);
			for (int k = 0; k < r.pointCount(e); k++) {
				double x = r.xs(e)[k], y = r.ys(e)[k];
				assertTrue(Double.isFinite(x) && Double.isFinite(y));
				// no point leaves the drawing area by more than a small margin
				assertTrue(x > -100 && x < 1100 && y > -100 && y < 1100);
			}
			// bundled edges get longer, but not absurdly so
			assertTrue(Polyline.length(r.xs(e), r.ys(e)) < 3 * straight + 1);
		}
	}

	@Test
	public void veryShortEdgesStayStableNextToLongOnes() {
		// a 0.01-unit edge in a 1000-unit drawing: kP would be huge without the spring clamp
		double[][] edges = { { 0, 0, 1000, 0 }, { 500, 300, 500.01, 300 }, { 500, 302, 500.02, 302 }, { 0, 20, 1000, 20 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		for (int e = 0; e < r.edgeCount(); e++) {
			double straight = Math.hypot(edges[e][2] - edges[e][0], edges[e][3] - edges[e][1]);
			assertTrue(Polyline.length(r.xs(e), r.ys(e)) < 2 * straight + 1e-6);
			for (int k = 0; k < r.pointCount(e); k++)
				assertTrue(Double.isFinite(r.xs(e)[k]) && Math.abs(r.ys(e)[k]) < 400);
		}
	}

	@Test
	public void smoothingIsAppliedToTheResult() {
		double[][] edges = randomEdges(200, 3);
		BundlingResult raw = bundle(BundlingParameters.defaults(), edges, null);
		BundlingResult smooth = bundle(BundlingParameters.builder().smoothing(0.5).build(), edges, null);
		double rawLen = 0, smoothLen = 0;
		for (int e = 0; e < raw.edgeCount(); e++) {
			rawLen += Polyline.length(raw.xs(e), raw.ys(e));
			smoothLen += Polyline.length(smooth.xs(e), smooth.ys(e));
		}
		assertTrue(smoothLen < rawLen);
	}

	@Test
	public void inverseSquareModelAlsoBundles() {
		double[][] edges = { { 0, 0, 100, 0 }, { 0, 10, 100, 10 } };
		BundlingResult r = bundle(BundlingParameters.builder().inverseSquare(true).build(), edges, null);
		assertTrue(midDistance(r, 0, 1) < 2.0);
	}

	@Test
	public void cancellationStopsEarlyAndReportsIt() {
		double[][] edges = randomEdges(500, 4);
		int n = edges.length;
		double[] x0 = new double[n], y0 = new double[n], x1 = new double[n], y1 = new double[n];
		for (int i = 0; i < n; i++) {
			x0[i] = edges[i][0]; y0[i] = edges[i][1]; x1[i] = edges[i][2]; y1[i] = edges[i][3];
		}
		AtomicInteger reports = new AtomicInteger();
		BundlingProgress progress = new BundlingProgress() {
			@Override
			public boolean isCancelled() {
				return reports.get() > 5;
			}

			@Override
			public void report(double fraction, String status) {
				assertTrue(fraction >= 0 && fraction <= 1);
				reports.incrementAndGet();
			}
		};
		BundlingResult r = new ForceDirectedEdgeBundler().bundle(x0, y0, x1, y1, null, progress);
		assertTrue(r.isCancelled());
		assertEquals(n, r.edgeCount());
		for (int e = 0; e < n; e++) {
			assertEquals(x0[e], r.xs(e)[0], D);
			assertEquals(x1[e], r.xs(e)[r.pointCount(e) - 1], D);
		}
	}

	@Test
	public void resampledOutputHasRequestedHandles() {
		double[][] edges = { { 0, 0, 100, 0 }, { 0, 10, 100, 10 } };
		BundlingResult r = bundle(BundlingParameters.defaults(), edges, null);
		double[][] h = r.resampled(0, 8);
		assertEquals(10, h[0].length);
		assertEquals(0, h[0][0], D);
		assertEquals(100, h[0][9], D);
	}

	@Test(expected = IllegalArgumentException.class)
	public void mismatchedArraysAreRejected() {
		new ForceDirectedEdgeBundler().bundle(new double[2], new double[2], new double[3], new double[2], null, null);
	}

	@Test(expected = IllegalArgumentException.class)
	public void invalidParametersAreRejected() {
		BundlingParameters.builder().stepSize(0).build();
	}

	@Test
	public void parameterDerivedCountsMatchThePaperSchedule() {
		BundlingParameters p = BundlingParameters.defaults();
		assertEquals(32, p.finalSubdivisions());
		// 50 + 33 + 22 + 14 + 9 + 6 = 134 with integer truncation of 50 * (2/3)^c
		assertEquals(134, p.totalIterations());
	}

	private static double[][] randomEdges(int n, long seed) {
		Random rnd = new Random(seed);
		double[][] edges = new double[n][4];
		for (int i = 0; i < n; i++)
			for (int k = 0; k < 4; k++)
				edges[i][k] = rnd.nextDouble() * 1000;
		return edges;
	}
}
