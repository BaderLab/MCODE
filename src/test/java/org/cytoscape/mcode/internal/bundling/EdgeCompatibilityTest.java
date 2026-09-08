package org.cytoscape.mcode.internal.bundling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.bundling.EdgeCompatibility;

public class EdgeCompatibilityTest {

	private static final double D = 1e-9;

	@Test
	public void angleIsOneForParallelAndZeroForPerpendicular() {
		assertEquals(1.0, EdgeCompatibility.angle(0, 0, 10, 0, 0, 5, 10, 5), D);
		assertEquals(1.0, EdgeCompatibility.angle(0, 0, 10, 0, 10, 5, 0, 5), D); // antiparallel counts as parallel
		assertEquals(0.0, EdgeCompatibility.angle(0, 0, 10, 0, 5, -5, 5, 5), D);
		assertEquals(Math.cos(Math.PI / 4), EdgeCompatibility.angle(0, 0, 10, 0, 0, 0, 10, 10), D);
	}

	@Test
	public void signedCosineKeepsDirection() {
		assertEquals(1.0, EdgeCompatibility.signedCosine(0, 0, 10, 0, 0, 5, 10, 5), D);
		assertEquals(-1.0, EdgeCompatibility.signedCosine(0, 0, 10, 0, 10, 5, 0, 5), D);
		assertEquals(0.0, EdgeCompatibility.signedCosine(0, 0, 0, 0, 0, 5, 10, 5), D); // zero-length edge
	}

	@Test
	public void scaleIsOneForEqualLengthsAndDecreasesWithRatio() {
		assertEquals(1.0, EdgeCompatibility.scale(7, 7), D);
		// lengths 1 and 2: lavg = 1.5 -> 2 / (1.5/1 + 2/1.5) = 0.70588...
		assertEquals(2.0 / (1.5 + 2.0 / 1.5), EdgeCompatibility.scale(1, 2), D);
		assertEquals(EdgeCompatibility.scale(1, 2), EdgeCompatibility.scale(2, 1), D);
		assertTrue(EdgeCompatibility.scale(1, 100) < 0.05);
		assertEquals(0.0, EdgeCompatibility.scale(0, 5), D);
	}

	@Test
	public void positionIsOneForCoincidentMidpointsAndHalfAtAverageLength() {
		assertEquals(1.0, EdgeCompatibility.position(10, 10, 3, 4, 3, 4), D);
		assertEquals(0.5, EdgeCompatibility.position(10, 10, 0, 0, 10, 0), D);
		assertEquals(0.5, EdgeCompatibility.position(10, 10, 0, 0, 0, 10), D);
	}

	@Test
	public void visibilityIsOneForAlignedParallelEdgesAndZeroWhenOutOfSight() {
		// Q directly "above" P with the same x range: Im coincides with Pm
		assertEquals(1.0, EdgeCompatibility.visibility(0, 0, 10, 0, 0, 5, 10, 5), D);
		assertEquals(1.0, EdgeCompatibility.visibilityCompatibility(0, 0, 10, 0, 0, 5, 10, 5), D);
		// Q shifted by half its length: |Pm - Im| = 5, |I0 - I1| = 10 -> 1 - 2*5/10 = 0
		assertEquals(0.0, EdgeCompatibility.visibility(0, 0, 10, 0, 5, 5, 15, 5), D);
		// Q shifted by a quarter: 1 - 2*2.5/10 = 0.5
		assertEquals(0.5, EdgeCompatibility.visibility(0, 0, 10, 0, 2.5, 5, 12.5, 5), D);
		// Q completely beyond P's end: clamps at 0, never negative
		assertEquals(0.0, EdgeCompatibility.visibility(0, 0, 10, 0, 20, 5, 30, 5), D);
	}

	@Test
	public void visibilityCompatibilityIsSymmetricMinimum() {
		double pq = EdgeCompatibility.visibility(0, 0, 10, 0, 2, 3, 8, 3);
		double qp = EdgeCompatibility.visibility(2, 3, 8, 3, 0, 0, 10, 0);
		assertEquals(Math.min(pq, qp), EdgeCompatibility.visibilityCompatibility(0, 0, 10, 0, 2, 3, 8, 3), D);
		assertEquals(EdgeCompatibility.visibilityCompatibility(0, 0, 10, 0, 2, 3, 8, 3),
				EdgeCompatibility.visibilityCompatibility(2, 3, 8, 3, 0, 0, 10, 0), D);
	}

	@Test
	public void totalIsProductOfMeasuresAndPrunesBelowThreshold() {
		double px0 = 0, py0 = 0, px1 = 10, py1 = 0, qx0 = 1, qy0 = 2, qx1 = 9, qy1 = 3;
		double lp = 10, lq = Math.hypot(8, 1);
		double expected = EdgeCompatibility.angle(px0, py0, px1, py1, qx0, qy0, qx1, qy1)
				* EdgeCompatibility.scale(lp, lq)
				* EdgeCompatibility.position(lp, lq, 5, 0, 5, 2.5)
				* EdgeCompatibility.visibilityCompatibility(px0, py0, px1, py1, qx0, qy0, qx1, qy1);
		assertTrue(expected > 0.6);
		assertEquals(expected, EdgeCompatibility.total(px0, py0, px1, py1, qx0, qy0, qx1, qy1, 0.0), D);
		assertEquals(expected, EdgeCompatibility.total(px0, py0, px1, py1, qx0, qy0, qx1, qy1, 0.6), D);
		assertEquals(0.0, EdgeCompatibility.total(px0, py0, px1, py1, qx0, qy0, qx1, qy1, expected + 0.01), D);
		// perpendicular edges never interact
		assertEquals(0.0, EdgeCompatibility.total(0, 0, 10, 0, 5, -5, 5, 5, 0.0), D);
	}

	@Test
	public void identicalEdgesAreFullyCompatible() {
		assertEquals(1.0, EdgeCompatibility.total(0, 0, 10, 0, 0, 0, 10, 0, 0.0), D);
	}
}
