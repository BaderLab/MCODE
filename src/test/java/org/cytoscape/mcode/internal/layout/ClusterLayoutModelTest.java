package org.cytoscape.mcode.internal.layout;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutModel;
import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutModel.Options;
import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutModel.Result;

public class ClusterLayoutModelTest {

	private static final double NODE = 30;

	/** Three planted clusters of the given sizes, `unclustered` extra nodes, random edges. */
	private static int[][] graph(int[] sizes, int unclustered, int interEdges, long seed) {
		int n = Arrays.stream(sizes).sum() + unclustered;
		int[] clusterOf = new int[n];
		int k = 0;
		for (int c = 0; c < sizes.length; c++)
			for (int i = 0; i < sizes[c]; i++)
				clusterOf[k++] = c;
		for (; k < n; k++)
			clusterOf[k] = -1;
		Random rnd = new Random(seed);
		int[] src = new int[interEdges], tgt = new int[interEdges];
		for (int e = 0; e < interEdges; e++) {
			src[e] = rnd.nextInt(n);
			do {
				tgt[e] = rnd.nextInt(n);
			} while (tgt[e] == src[e]);
		}
		return new int[][] { clusterOf, src, tgt };
	}

	private static Result run(int[][] g, int clusterCount, Options o) {
		double[] size = new double[g[0].length];
		Arrays.fill(size, NODE);
		return ClusterLayoutModel.layout(g[0], clusterCount, g[1], g[2], size, null, o, () -> false);
	}

	@Test
	public void everyNodeGetsAFinitePositionAndNodesDoNotCoincide() {
		int[][] g = graph(new int[] { 40, 12, 1 }, 25, 300, 1);
		Result r = run(g, 3, new Options());
		int n = g[0].length;
		for (int i = 0; i < n; i++) {
			assertTrue(Double.isFinite(r.x[i]) && Double.isFinite(r.y[i]));
			for (int j = i + 1; j < n; j++)
				assertTrue("nodes " + i + " and " + j + " overlap",
						Math.hypot(r.x[i] - r.x[j], r.y[i] - r.y[j]) >= NODE * 0.9);
		}
	}

	@Test
	public void clusterDisksDoNotOverlapAndMembersStayInsideTheirDisk() {
		int[][] g = graph(new int[] { 60, 30, 30, 5, 5 }, 40, 600, 2);
		Options o = new Options();
		Result r = run(g, 5, o);
		for (int a = 0; a < 5; a++)
			for (int b = a + 1; b < 5; b++) {
				double d = Math.hypot(r.clusterX[a] - r.clusterX[b], r.clusterY[a] - r.clusterY[b]);
				assertTrue("disks " + a + "," + b + " overlap: " + d,
						d >= r.clusterRadius[a] + r.clusterRadius[b] + o.clusterSpacing - 1e-6);
			}
		for (int i = 0; i < g[0].length; i++) {
			int c = g[0][i];
			if (c < 0)
				continue;
			double d = Math.hypot(r.x[i] - r.clusterX[c], r.y[i] - r.clusterY[c]);
			assertTrue(d <= r.clusterRadius[c] + 1e-6);
		}
	}

	@Test
	public void highestScoreSitsAtTheClusterCenter() {
		int[] clusterOf = { 0, 0, 0, 0, 0, 0, 0 };
		double[] score = { 1, 2, 9, 3, 4, 5, 6 };
		double[] size = new double[7];
		Arrays.fill(size, NODE);
		Result r = ClusterLayoutModel.layout(clusterOf, 1, new int[0], new int[0], size, score, new Options(),
				() -> false);
		assertEquals(r.clusterX[0], r.x[2], 1e-9);
		assertEquals(r.clusterY[0], r.y[2], 1e-9);
		for (int i = 0; i < 7; i++)
			if (i != 2)
				assertTrue(Math.hypot(r.x[i] - r.clusterX[0], r.y[i] - r.clusterY[0]) > NODE / 2);
	}

	@Test
	public void satellitesSitAroundTheClusterTheyConnectToMost() {
		// clusters 0 (nodes 0-4) and 1 (nodes 5-9); node 10 has 3 edges to cluster 1 and 1 to cluster 0
		int[] clusterOf = { 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, -1 };
		int[] src = { 10, 10, 10, 10 }, tgt = { 5, 6, 7, 0 };
		double[] size = new double[11];
		Arrays.fill(size, NODE);
		Result r = ClusterLayoutModel.layout(clusterOf, 2, src, tgt, size, null, new Options(), () -> false);
		double d0 = Math.hypot(r.x[10] - r.clusterX[0], r.y[10] - r.clusterY[0]);
		double d1 = Math.hypot(r.x[10] - r.clusterX[1], r.y[10] - r.clusterY[1]);
		assertTrue(d1 < d0);
		assertTrue(d1 <= r.clusterRadius[1] + 1e-6); // inside the satellite ring counted in the radius
	}

	@Test
	public void unclusteredNodesFormTheirOwnDisksWhenSatellitesAreOff() {
		int[] clusterOf = { 0, 0, 0, 1, 1, 1, -1, -1, -1 };
		int[] src = { 6, 7, 7 }, tgt = { 0, 3, 8 }; // 6 alone; 7-8 form a component
		double[] size = new double[9];
		Arrays.fill(size, NODE);
		Options o = new Options();
		o.satellites = false;
		Result r = ClusterLayoutModel.layout(clusterOf, 2, src, tgt, size, null, o, () -> false);
		assertEquals(4, r.clusterX.length); // 2 clusters + 2 component disks
		for (int i = 6; i < 9; i++)
			for (int c = 0; c < 2; c++)
				assertTrue(Math.hypot(r.x[i] - r.clusterX[c], r.y[i] - r.clusterY[c]) > r.clusterRadius[c]);
		// 7 and 8 share a disk, 6 is elsewhere
		assertTrue(Math.hypot(r.x[7] - r.x[8], r.y[7] - r.y[8]) < Math.hypot(r.x[7] - r.x[6], r.y[7] - r.y[6]));
	}

	@Test
	public void satellitesAttachByGraphDistanceInHopOrder() {
		// cluster 0 = nodes 0-4 (core radius 65 -> first satellite ring holds 14 nodes at radius 115);
		// nodes 5-18 touch the cluster (hop 1), nodes 19-25 only touch node 5 (hop 2)
		int n = 26;
		int[] clusterOf = new int[n];
		Arrays.fill(clusterOf, -1);
		for (int i = 0; i < 5; i++)
			clusterOf[i] = 0;
		int[] src = new int[21], tgt = new int[21];
		int e = 0;
		for (int i = 5; i <= 18; i++) { src[e] = i; tgt[e++] = 0; }
		for (int i = 19; i <= 25; i++) { src[e] = i; tgt[e++] = 5; }
		double[] size = new double[n];
		Arrays.fill(size, NODE);
		Result r = ClusterLayoutModel.layout(clusterOf, 1, src, tgt, size, null, new Options(), () -> false);
		assertEquals(1, r.clusterX.length);
		double maxHop1 = 0, minHop2 = Double.MAX_VALUE;
		for (int i = 5; i <= 18; i++)
			maxHop1 = Math.max(maxHop1, Math.hypot(r.x[i] - r.clusterX[0], r.y[i] - r.clusterY[0]));
		for (int i = 19; i <= 25; i++)
			minHop2 = Math.min(minHop2, Math.hypot(r.x[i] - r.clusterX[0], r.y[i] - r.clusterY[0]));
		assertTrue("hop-1 nodes must be inside hop-2 nodes: " + maxHop1 + " vs " + minHop2, maxHop1 < minHop2);
		for (int i = 5; i < n; i++)
			assertTrue(Math.hypot(r.x[i] - r.clusterX[0], r.y[i] - r.clusterY[0]) <= r.clusterRadius[0] + 1e-6);
	}

	@Test
	public void isolatedNodesFormAGridOutsideEverything() {
		int[] clusterOf = { 0, 0, 0, -1, -1, -1, -1 };
		double[] size = new double[7];
		Arrays.fill(size, NODE);
		Result r = ClusterLayoutModel.layout(clusterOf, 1, new int[0], new int[0], size, null, new Options(),
				() -> false);
		for (int i = 3; i < 7; i++)
			assertTrue(r.x[i] > r.clusterX[0] + r.clusterRadius[0]);
	}

	@Test
	public void deterministicForTheSameInput() {
		int[][] g = graph(new int[] { 20, 20, 20 }, 30, 200, 3);
		Result a = run(g, 3, new Options()), b = run(g, 3, new Options());
		assertArrayEquals(a.x, b.x, 0.0);
		assertArrayEquals(a.y, b.y, 0.0);
	}

	@Test
	public void hundredsOfSingletonClustersStayFiniteAndCompact() {
		// every node its own cluster (e.g. layout attribute = "name"), hubs with many edges
		int n = 500;
		int[] clusterOf = new int[n];
		for (int i = 0; i < n; i++)
			clusterOf[i] = i;
		Random rnd = new Random(5);
		int[] src = new int[1500], tgt = new int[1500];
		for (int e = 0; e < 1500; e++) {
			src[e] = rnd.nextInt(20); // 20 hubs
			tgt[e] = 20 + rnd.nextInt(n - 20);
		}
		double[] size = new double[n];
		Arrays.fill(size, NODE);
		long t0 = System.currentTimeMillis();
		Result r = ClusterLayoutModel.layout(clusterOf, n, src, tgt, size, null, new Options(), () -> false);
		long ms = System.currentTimeMillis() - t0;
		double maxCoord = 0;
		for (int i = 0; i < n; i++) {
			assertTrue(Double.isFinite(r.x[i]) && Double.isFinite(r.y[i]));
			maxCoord = Math.max(maxCoord, Math.max(Math.abs(r.x[i]), Math.abs(r.y[i])));
		}
		// 500 disks of ~30 units plus 100 gaps: the drawing cannot legitimately be wider than ~65k units
		assertTrue("layout exploded: " + maxCoord, maxCoord < 500 * (NODE + 100));
		assertTrue("too slow: " + ms + " ms", ms < 20_000);
	}

	@Test
	public void emptyInputAndNoClusters() {
		Result empty = ClusterLayoutModel.layout(new int[0], 0, new int[0], new int[0], new double[0], null,
				new Options(), () -> false);
		assertEquals(0, empty.x.length);
		int[] clusterOf = { -1, -1, -1 };
		int[] src = { 0, 1 }, tgt = { 1, 2 };
		Result r = ClusterLayoutModel.layout(clusterOf, 0, src, tgt, new double[] { 30, 30, 30 }, null,
				new Options(), () -> false);
		for (int i = 0; i < 3; i++)
			assertTrue(Double.isFinite(r.x[i]) && Double.isFinite(r.y[i]));
	}
}
