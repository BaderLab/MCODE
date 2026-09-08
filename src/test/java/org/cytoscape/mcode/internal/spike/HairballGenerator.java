package org.cytoscape.mcode.internal.spike;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNode;

/**
 * Generates synthetic "hairball" networks with planted partitions: a number of dense clusters
 * plus a pool of unclustered nodes, connected by random inter-cluster edges.
 * <p>
 * The generator produces plain arrays (node count, edge endpoints, cluster membership) and can also
 * build a {@link CyNetwork} from them, so the same graphs serve both the pure-Java bundling
 * benchmarks and MCODE timing tests.
 */
public class HairballGenerator {

	/** Immutable description of a generated graph. */
	public static final class Graph {
		public final int nodeCount;
		/** Cluster index per node, or -1 when the node is unclustered. */
		public final int[] clusterOf;
		public final int clusterCount;
		public final int[] edgeSource;
		public final int[] edgeTarget;

		Graph(int nodeCount, int[] clusterOf, int clusterCount, int[] edgeSource, int[] edgeTarget) {
			this.nodeCount = nodeCount;
			this.clusterOf = clusterOf;
			this.clusterCount = clusterCount;
			this.edgeSource = edgeSource;
			this.edgeTarget = edgeTarget;
		}

		public int edgeCount() {
			return edgeSource.length;
		}

		/** Number of edges whose endpoints are in different clusters or unclustered. */
		public int interClusterEdgeCount() {
			int n = 0;
			for (int e = 0; e < edgeSource.length; e++) {
				int a = clusterOf[edgeSource[e]], b = clusterOf[edgeTarget[e]];
				if (a < 0 || b < 0 || a != b)
					n++;
			}
			return n;
		}

		/** Builds a CyNetwork with the same topology; node index i becomes the i-th added node. */
		public List<CyNode> populate(CyNetwork net) {
			List<CyNode> nodes = new ArrayList<>(nodeCount);
			for (int i = 0; i < nodeCount; i++)
				nodes.add(net.addNode());
			for (int e = 0; e < edgeSource.length; e++)
				net.addEdge(nodes.get(edgeSource[e]), nodes.get(edgeTarget[e]), false);
			return nodes;
		}
	}

	/**
	 * @param clusterCount number of planted clusters
	 * @param clusterSize nodes per cluster
	 * @param unclustered number of nodes that belong to no cluster
	 * @param pIn probability of an edge between two nodes of the same cluster
	 * @param interEdges number of random edges between nodes of different clusters (or unclustered)
	 * @param seed random seed for reproducibility
	 */
	public static Graph generate(int clusterCount, int clusterSize, int unclustered, double pIn, int interEdges,
			long seed) {
		Random rnd = new Random(seed);
		int nodeCount = clusterCount * clusterSize + unclustered;
		int[] clusterOf = new int[nodeCount];
		for (int i = 0; i < nodeCount; i++)
			clusterOf[i] = i < clusterCount * clusterSize ? i / clusterSize : -1;

		List<int[]> edges = new ArrayList<>();
		Set<Long> seen = new HashSet<>();

		// Intra-cluster edges
		for (int c = 0; c < clusterCount; c++) {
			int base = c * clusterSize;
			for (int i = 0; i < clusterSize; i++)
				for (int j = i + 1; j < clusterSize; j++)
					if (rnd.nextDouble() < pIn)
						add(edges, seen, base + i, base + j);
		}
		// Inter-cluster / unclustered edges
		int added = 0;
		while (added < interEdges) {
			int a = rnd.nextInt(nodeCount), b = rnd.nextInt(nodeCount);
			if (a == b || (clusterOf[a] >= 0 && clusterOf[a] == clusterOf[b]))
				continue;
			if (add(edges, seen, a, b))
				added++;
		}

		int[] src = new int[edges.size()], tgt = new int[edges.size()];
		for (int e = 0; e < edges.size(); e++) {
			src[e] = edges.get(e)[0];
			tgt[e] = edges.get(e)[1];
		}
		return new Graph(nodeCount, clusterOf, clusterCount, src, tgt);
	}

	private static boolean add(List<int[]> edges, Set<Long> seen, int a, int b) {
		int lo = Math.min(a, b), hi = Math.max(a, b);
		if (!seen.add(((long) lo << 32) | hi))
			return false;
		edges.add(new int[] { lo, hi });
		return true;
	}

	/**
	 * Node positions resembling the planned two-level layout: clusters as disks placed on a ring,
	 * members uniformly inside their disk, unclustered nodes on an outer ring.
	 * Returns {x[], y[]}.
	 */
	public static double[][] clusterLayout(Graph g, long seed) {
		Random rnd = new Random(seed);
		double[] x = new double[g.nodeCount], y = new double[g.nodeCount];
		int[] size = new int[g.clusterCount];
		for (int c : g.clusterOf)
			if (c >= 0)
				size[c]++;
		double nodeSpacing = 40;
		double[] radius = new double[g.clusterCount];
		double perimeter = 0;
		for (int c = 0; c < g.clusterCount; c++) {
			radius[c] = nodeSpacing * Math.sqrt(size[c]) / 2 + nodeSpacing;
			perimeter += 2 * radius[c] + nodeSpacing;
		}
		double ringR = Math.max(perimeter / (2 * Math.PI), 2 * nodeSpacing);
		double[] cx = new double[g.clusterCount], cy = new double[g.clusterCount];
		double angle = 0;
		for (int c = 0; c < g.clusterCount; c++) {
			double step = (2 * radius[c] + nodeSpacing) / ringR;
			angle += step / 2;
			cx[c] = ringR * Math.cos(angle);
			cy[c] = ringR * Math.sin(angle);
			angle += step / 2;
		}
		double outerR = ringR + 3 * nodeSpacing + (radius.length > 0 ? max(radius) : 0);
		for (int i = 0; i < g.nodeCount; i++) {
			int c = g.clusterOf[i];
			if (c >= 0) {
				double r = (radius[c] - nodeSpacing) * Math.sqrt(rnd.nextDouble());
				double a = rnd.nextDouble() * 2 * Math.PI;
				x[i] = cx[c] + r * Math.cos(a);
				y[i] = cy[c] + r * Math.sin(a);
			} else {
				double a = rnd.nextDouble() * 2 * Math.PI;
				x[i] = outerR * Math.cos(a);
				y[i] = outerR * Math.sin(a);
			}
		}
		return new double[][] { x, y };
	}

	/** Uniformly random node positions in a square; the classic hairball. */
	public static double[][] randomLayout(Graph g, double side, long seed) {
		Random rnd = new Random(seed);
		double[] x = new double[g.nodeCount], y = new double[g.nodeCount];
		for (int i = 0; i < g.nodeCount; i++) {
			x[i] = rnd.nextDouble() * side;
			y[i] = rnd.nextDouble() * side;
		}
		return new double[][] { x, y };
	}

	private static double max(double[] a) {
		double m = Double.NEGATIVE_INFINITY;
		for (double v : a)
			m = Math.max(m, v);
		return m;
	}
}
