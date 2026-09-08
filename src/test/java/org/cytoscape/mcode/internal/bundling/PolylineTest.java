package org.cytoscape.mcode.internal.bundling;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.bundling.Polyline;

public class PolylineTest {

	private static final double D = 1e-9;

	@Test
	public void resampleStraightSegmentIsUniform() {
		double[][] r = Polyline.resample(new double[] { 0, 10 }, new double[] { 0, 0 }, 3);
		assertArrayEquals(new double[] { 0, 2.5, 5, 7.5, 10 }, r[0], D);
		assertArrayEquals(new double[] { 0, 0, 0, 0, 0 }, r[1], D);
	}

	@Test
	public void resamplePreservesEndPointsAndCount() {
		double[] xs = { 0, 1, 3, 3, 4 }, ys = { 0, 2, 2, -1, 0 };
		double[][] r = Polyline.resample(xs, ys, 7);
		assertEquals(9, r[0].length);
		assertEquals(0, r[0][0], D);
		assertEquals(0, r[1][0], D);
		assertEquals(4, r[0][8], D);
		assertEquals(0, r[1][8], D);
		// arc length is preserved up to the polygonal approximation error, and never exceeded
		assertTrue(Polyline.length(r[0], r[1]) <= Polyline.length(xs, ys) + D);
	}

	@Test
	public void resampleSpacesPointsEvenlyByArcLength() {
		double[] xs = { 0, 0, 10 }, ys = { 0, 10, 10 }; // L-shape, length 20
		double[][] r = Polyline.resample(xs, ys, 3);
		// targets at arc length 5, 10, 15 -> (0,5), (0,10), (5,10)
		assertArrayEquals(new double[] { 0, 0, 0, 5, 10 }, r[0], D);
		assertArrayEquals(new double[] { 0, 5, 10, 10, 10 }, r[1], D);
	}

	@Test
	public void resampleDegenerateAndZeroInterior() {
		double[][] r = Polyline.resample(new double[] { 3, 3 }, new double[] { 4, 4 }, 3);
		assertArrayEquals(new double[] { 3, 3, 3, 3, 3 }, r[0], D);
		assertArrayEquals(new double[] { 4, 4, 4, 4, 4 }, r[1], D);
		r = Polyline.resample(new double[] { 0, 5, 10 }, new double[] { 0, 5, 0 }, 0);
		assertArrayEquals(new double[] { 0, 10 }, r[0], D);
		assertArrayEquals(new double[] { 0, 0 }, r[1], D);
	}

	@Test
	public void smoothReducesJaggednessAndKeepsEndPoints() {
		int n = 34;
		double[] xs = new double[n], ys = new double[n];
		for (int k = 0; k < n; k++) {
			xs[k] = k;
			ys[k] = (k == 0 || k == n - 1) ? 0 : (k % 2 == 0 ? 1 : -1);
		}
		double[][] s = Polyline.smooth(xs, ys, 0.5);
		assertEquals(0, s[0][0], D);
		assertEquals(0, s[1][0], D);
		assertEquals(n - 1, s[0][n - 1], D);
		assertEquals(0, s[1][n - 1], D);
		assertTrue(Polyline.length(s[0], s[1]) < Polyline.length(xs, ys));
		for (int k = 1; k < n - 1; k++)
			assertTrue(Math.abs(s[1][k]) < 0.5);
	}

	@Test
	public void smoothWithZeroAmountIsIdentity() {
		double[] xs = { 0, 1, 2, 3 }, ys = { 0, 5, -5, 0 };
		double[][] s = Polyline.smooth(xs, ys, 0);
		assertArrayEquals(xs, s[0], D);
		assertArrayEquals(ys, s[1], D);
	}
}
