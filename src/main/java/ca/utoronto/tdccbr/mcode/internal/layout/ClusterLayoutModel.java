package ca.utoronto.tdccbr.mcode.internal.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Two-level cluster layout, computed on plain arrays with no Cytoscape dependency.
 * <ol>
 * <li>Members of each cluster are packed on concentric rings ordered by score (best in the center).</li>
 * <li>Unclustered nodes become <em>satellites</em> of the nearest cluster by graph distance (a
 * level-synchronous BFS from all clustered nodes; ties go to the cluster with most connections), on
 * rings ordered by hop distance and by the direction of their other connections.</li>
 * <li>Cluster disks (members plus satellite rings) are placed by a small force-directed pass with
 * collision avoidance: connected clusters attract in proportion to their inter-cluster edge count,
 * every disk is pulled gently toward the center, and overlapping disks are pushed apart.</li>
 * <li>Unclustered nodes that reach no cluster form one disk per connected component; isolated nodes
 * go into a grid to the right.</li>
 * </ol>
 * The result is centered on the origin; callers translate it where they need it.
 */
public final class ClusterLayoutModel {

	/** Layout options. */
	public static final class Options {
		/** Gap between neighbouring nodes, in view units. */
		public double nodeSpacing = 20;
		/** Gap between cluster disks, in view units. */
		public double clusterSpacing = 100;
		/** Attach unclustered nodes to the nearest cluster; otherwise they form disks per connected component. */
		public boolean satellites = true;
		/** Iterations of the cluster placement pass. */
		public int iterations = 300;
	}

	/** Result: node coordinates plus the cluster geometry, for tests and diagnostics. */
	public static final class Result {
		public final double[] x, y;
		public final double[] clusterX, clusterY, clusterRadius;

		Result(double[] x, double[] y, double[] cx, double[] cy, double[] cr) {
			this.x = x;
			this.y = y;
			this.clusterX = cx;
			this.clusterY = cy;
			this.clusterRadius = cr;
		}
	}

	private ClusterLayoutModel() {
	}

	/**
	 * @param clusterOf cluster index per node, {@link NodeClusterMap#NONE} for unclustered nodes
	 * @param clusterCount number of clusters (indices 0 to clusterCount - 1)
	 * @param edgeSrc source node index per edge
	 * @param edgeTgt target node index per edge
	 * @param nodeSize node diameter per node (width or height, whichever is larger)
	 * @param score ordering score per node (higher = closer to the cluster center), or null for degree
	 * @param options layout options
	 * @param cancelled polled between phases; when it returns true the result is whatever was computed
	 */
	public static Result layout(int[] clusterOf, int clusterCount, int[] edgeSrc, int[] edgeTgt, double[] nodeSize,
			double[] score, Options options, BooleanSupplier cancelled) {
		int n = clusterOf.length;
		double[] x = new double[n], y = new double[n];
		if (n == 0)
			return new Result(x, y, new double[0], new double[0], new double[0]);

		double diameter = 10;
		for (double s : nodeSize)
			if (Double.isFinite(s))
				diameter = Math.max(diameter, s);
		final double step = diameter + options.nodeSpacing; // center-to-center distance of neighbours

		// adjacency (self-loops ignored) and degree
		int[] degree = new int[n];
		for (int e = 0; e < edgeSrc.length; e++) {
			if (edgeSrc[e] == edgeTgt[e])
				continue;
			degree[edgeSrc[e]]++;
			degree[edgeTgt[e]]++;
		}
		int[][] adj = new int[n][];
		for (int i = 0; i < n; i++)
			adj[i] = new int[degree[i]];
		int[] fill = new int[n];
		for (int e = 0; e < edgeSrc.length; e++) {
			int a = edgeSrc[e], b = edgeTgt[e];
			if (a == b)
				continue;
			adj[a][fill[a]++] = b;
			adj[b][fill[b]++] = a;
		}
		double[] order = score != null ? score : toDouble(degree);
		Comparator<Integer> byScore = (a, b) -> {
			int cmp = Double.compare(order[b], order[a]);
			if (cmp == 0)
				cmp = Integer.compare(degree[b], degree[a]);
			return cmp != 0 ? cmp : Integer.compare(a, b);
		};
		Comparator<Integer> byDegree = (a, b) -> {
			int cmp = Integer.compare(degree[b], degree[a]);
			return cmp != 0 ? cmp : Integer.compare(a, b);
		};

		// --- members per cluster, ordered by score ---------------------------------------------
		List<List<Integer>> members = new ArrayList<>();
		for (int c = 0; c < clusterCount; c++)
			members.add(new ArrayList<>());
		for (int i = 0; i < n; i++)
			if (clusterOf[i] >= 0 && clusterOf[i] < clusterCount)
				members.get(clusterOf[i]).add(i);
		for (List<Integer> m : members)
			m.sort(byScore);

		// --- satellites: unclustered nodes attached to the nearest cluster by graph distance ------
		// Level-synchronous multi-source BFS from all clustered nodes. At each level a node joins the
		// cluster it has most connections to among the already assigned nodes of the previous level.
		int[] home = new int[n], hop = new int[n];
		Arrays.fill(home, -1);
		List<List<Integer>> satellites = new ArrayList<>();
		for (int c = 0; c < clusterCount; c++)
			satellites.add(new ArrayList<>());
		if (options.satellites && clusterCount > 0) {
			List<Integer> frontier = new ArrayList<>();
			for (int i = 0; i < n; i++)
				if (clusterOf[i] >= 0 && clusterOf[i] < clusterCount) {
					home[i] = clusterOf[i];
					frontier.add(i);
				}
			int level = 0;
			while (!frontier.isEmpty()) {
				level++;
				Map<Integer, Map<Integer, Integer>> votes = new HashMap<>();
				for (int u : frontier)
					for (int v : adj[u])
						if (home[v] < 0 && clusterOf[v] < 0)
							votes.computeIfAbsent(v, k -> new HashMap<>()).merge(home[u], 1, Integer::sum);
				List<Integer> next = new ArrayList<>(votes.keySet());
				next.sort(null); // deterministic
				for (int v : next) {
					int best = -1, bestCount = -1;
					for (Map.Entry<Integer, Integer> en : votes.get(v).entrySet())
						if (en.getValue() > bestCount || (en.getValue() == bestCount && en.getKey() < best)) {
							best = en.getKey();
							bestCount = en.getValue();
						}
					home[v] = best;
					hop[v] = level;
					satellites.get(best).add(v);
				}
				frontier = next;
			}
		}

		// --- remaining unclustered nodes: connected components become disks of their own ---------
		List<Integer> isolated = new ArrayList<>();
		List<List<Integer>> components = new ArrayList<>();
		{
			boolean[] seen = new boolean[n];
			for (int i = 0; i < n; i++) {
				if (clusterOf[i] >= 0 || home[i] >= 0 || seen[i])
					continue;
				if (degree[i] == 0) {
					isolated.add(i);
					seen[i] = true;
					continue;
				}
				List<Integer> comp = new ArrayList<>();
				Deque<Integer> stack = new ArrayDeque<>();
				stack.push(i);
				seen[i] = true;
				while (!stack.isEmpty()) {
					int u = stack.pop();
					comp.add(u);
					for (int v : adj[u])
						if (!seen[v] && clusterOf[v] < 0 && home[v] < 0) {
							seen[v] = true;
							stack.push(v);
						}
				}
				comp.sort(byDegree);
				components.add(comp);
			}
		}
		// disks = real clusters followed by component disks
		int disks = clusterCount + components.size();
		int[] diskOf = new int[n]; // disk index per node, -1 for isolated nodes
		Arrays.fill(diskOf, -1);
		List<List<Integer>> diskMembers = new ArrayList<>(members);
		for (List<Integer> comp : components)
			diskMembers.add(comp);
		for (int d = 0; d < disks; d++)
			for (int node : diskMembers.get(d))
				diskOf[node] = d;
		for (int i = 0; i < n; i++)
			if (home[i] >= 0 && clusterOf[i] < 0)
				diskOf[i] = home[i];

		// --- disk geometry: member rings, then satellite rings -----------------------------------
		double[] coreRadius = new double[disks], fullRadius = new double[disks];
		int[] satelliteRings = new int[disks];
		for (int d = 0; d < disks; d++) {
			int m = diskMembers.get(d).size();
			coreRadius[d] = m <= 1 ? diameter / 2 : ringRadius(ringCount(m, step) - 1, step) + diameter / 2;
			int s = d < clusterCount ? satellites.get(d).size() : 0;
			double r = coreRadius[d];
			int rings = 0;
			int remaining = s;
			while (remaining > 0) {
				r += step;
				rings++;
				remaining -= Math.max(1, (int) Math.floor(2 * Math.PI * r / step));
			}
			satelliteRings[d] = rings;
			fullRadius[d] = rings == 0 ? coreRadius[d] : r + diameter / 2;
		}

		// --- disk placement ------------------------------------------------------------------------
		double[] cx = new double[disks], cy = new double[disks];
		placeClusters(cx, cy, fullRadius, diskOf, edgeSrc, edgeTgt, options, cancelled);

		// --- member positions --------------------------------------------------------------------
		for (int d = 0; d < disks; d++) {
			List<Integer> m = diskMembers.get(d);
			int ringsNeeded = ringCount(m.size(), step);
			int idx = 0;
			for (int ring = 0; ring < ringsNeeded && idx < m.size(); ring++) {
				double r = ringRadius(ring, step);
				int cap = ring == 0 ? 1 : Math.max(1, (int) Math.floor(2 * Math.PI * r / step));
				int count = Math.min(cap, m.size() - idx);
				for (int k = 0; k < count; k++, idx++) {
					double a = 2 * Math.PI * k / count + ring * 0.5;
					int node = m.get(idx);
					x[node] = cx[d] + r * Math.cos(a);
					y[node] = cy[d] + r * Math.sin(a);
				}
			}
		}

		// --- satellite positions: rings by hop distance, ordered by preferred direction ----------
		for (int c = 0; c < clusterCount; c++) {
			List<Integer> sats = satellites.get(c);
			if (sats.isEmpty())
				continue;
			double[] angle = new double[n];
			for (int s : sats)
				angle[s] = preferredAngle(s, c, cx, cy, diskOf, edgeSrc, edgeTgt);
			sats.sort((a, b) -> {
				int cmp = Integer.compare(hop[a], hop[b]);
				return cmp != 0 ? cmp : Double.compare(angle[a], angle[b]);
			});
			int rings = satelliteRings[c];
			int idx = 0;
			for (int r = 0; r < rings && idx < sats.size(); r++) {
				double radius = coreRadius[c] + (r + 1) * step;
				int cap = Math.max(1, (int) Math.floor(2 * Math.PI * radius / step));
				int count = Math.min(cap, sats.size() - idx);
				List<Integer> onRing = new ArrayList<>(sats.subList(idx, idx + count));
				onRing.sort((a, b) -> Double.compare(angle[a], angle[b]));
				double start = angle[onRing.get(0)];
				for (int k = 0; k < count; k++) {
					int node = onRing.get(k);
					double a = start + 2 * Math.PI * k / count;
					x[node] = cx[c] + radius * Math.cos(a);
					y[node] = cy[c] + radius * Math.sin(a);
				}
				idx += count;
			}
		}

		// --- isolated nodes in a grid to the right of everything ---------------------------------
		if (!isolated.isEmpty()) {
			double extent = 0;
			for (int d = 0; d < disks; d++)
				extent = Math.max(extent, cx[d] + fullRadius[d]);
			int cols = (int) Math.ceil(Math.sqrt(isolated.size()));
			double left = extent + options.clusterSpacing;
			double top = -((isolated.size() + cols - 1) / cols) * step / 2;
			for (int k = 0; k < isolated.size(); k++) {
				x[isolated.get(k)] = left + (k % cols) * step;
				y[isolated.get(k)] = top + (k / cols) * step;
			}
		}

		return new Result(x, y, cx, cy, fullRadius);
	}

	// ---------------------------------------------------------------------------------------------

	/** Number of concentric rings (ring 0 = center node) needed for m nodes. */
	static int ringCount(int m, double step) {
		if (m <= 0)
			return 0;
		int rings = 1, placed = 1;
		while (placed < m) {
			placed += Math.max(1, (int) Math.floor(2 * Math.PI * ringRadius(rings, step) / step));
			rings++;
		}
		return rings;
	}

	static double ringRadius(int ring, double step) {
		return ring * step;
	}

	/**
	 * Direction (from the home cluster center) toward the other clusters a satellite connects to,
	 * so satellites can be placed on the side facing their partners. Nodes with no other connection
	 * are spread by index.
	 */
	private static double preferredAngle(int node, int home, double[] cx, double[] cy, int[] diskOf, int[] edgeSrc,
			int[] edgeTgt) {
		double vx = 0, vy = 0;
		for (int e = 0; e < edgeSrc.length; e++) {
			int other = edgeSrc[e] == node ? edgeTgt[e] : edgeTgt[e] == node ? edgeSrc[e] : -1;
			if (other < 0)
				continue;
			int oc = diskOf[other];
			if (oc >= 0 && oc != home) {
				vx += cx[oc] - cx[home];
				vy += cy[oc] - cy[home];
			}
		}
		if (Math.abs(vx) < 1e-9 && Math.abs(vy) < 1e-9)
			return 2 * Math.PI * ((node * 0.6180339887) % 1.0); // golden-ratio spread, deterministic
		return Math.atan2(vy, vx);
	}

	/** Force-directed placement of disks with collision avoidance. Deterministic. */
	private static void placeClusters(double[] cx, double[] cy, double[] radius, int[] diskOf, int[] edgeSrc,
			int[] edgeTgt, Options options, BooleanSupplier cancelled) {
		int c = cx.length;
		if (c == 0)
			return;
		if (c == 1) {
			cx[0] = 0;
			cy[0] = 0;
			return;
		}
		double gap = options.clusterSpacing;

		// inter-cluster edge weights
		Map<Long, Integer> weights = new HashMap<>();
		for (int e = 0; e < edgeSrc.length; e++) {
			int a = diskOf[edgeSrc[e]], b = diskOf[edgeTgt[e]];
			if (a < 0 || b < 0 || a == b)
				continue;
			long key = ((long) Math.min(a, b) << 32) | Math.max(a, b);
			weights.merge(key, 1, Integer::sum);
		}
		int m = weights.size();
		int[] ea = new int[m], eb = new int[m];
		double[] ew = new double[m];
		double maxW = 1;
		int k = 0;
		for (Map.Entry<Long, Integer> en : weights.entrySet()) {
			ea[k] = (int) (en.getKey() >> 32);
			eb[k] = (int) (en.getKey() & 0xffffffffL);
			ew[k] = en.getValue();
			maxW = Math.max(maxW, ew[k]);
			k++;
		}

		// initial positions: on a circle, in index (rank) order, large enough to avoid overlaps
		double perimeter = 0;
		for (double r : radius)
			perimeter += 2 * r + gap;
		double ring = Math.max(perimeter / (2 * Math.PI), 1);
		double angle = 0;
		for (int i = 0; i < c; i++) {
			double arc = (2 * radius[i] + gap) / ring;
			angle += arc / 2;
			cx[i] = ring * Math.cos(angle);
			cy[i] = ring * Math.sin(angle);
			angle += arc / 2;
		}

		// number of super-edges per cluster: pulls are averaged per cluster so a hub is not moved
		// once per edge (which made the placement diverge for hundreds of single-node clusters)
		int[] superDegree = new int[c];
		for (int e = 0; e < m; e++) {
			superDegree[ea[e]]++;
			superDegree[eb[e]]++;
		}
		// O(c^2) per iteration: keep the total work bounded for very many clusters
		int iterations = (int) Math.min(options.iterations, Math.max(20, 2e8 / ((double) c * c)));

		double[] dx = new double[c], dy = new double[c];
		for (int it = 0; it < iterations; it++) {
			if (cancelled != null && cancelled.getAsBoolean())
				break;
			double t = 1.0 - (double) it / iterations; // cooling
			Arrays.fill(dx, 0);
			Arrays.fill(dy, 0);
			// attraction along inter-cluster edges toward touching distance
			for (int e = 0; e < m; e++) {
				int a = ea[e], b = eb[e];
				double vx = cx[b] - cx[a], vy = cy[b] - cy[a];
				double d = Math.hypot(vx, vy);
				if (d < 1e-9)
					continue;
				double desired = radius[a] + radius[b] + gap;
				if (d <= desired)
					continue;
				double strength = 0.2 * Math.sqrt(ew[e] / maxW) * t;
				double move = (d - desired) * strength / 2;
				dx[a] += vx / d * move / superDegree[a];
				dy[a] += vy / d * move / superDegree[a];
				dx[b] -= vx / d * move / superDegree[b];
				dy[b] -= vy / d * move / superDegree[b];
			}
			// gravity toward the origin keeps unconnected clusters from drifting away
			for (int i = 0; i < c; i++) {
				dx[i] -= cx[i] * 0.02 * t;
				dy[i] -= cy[i] * 0.02 * t;
			}
			// apply, with the step of each disk capped to its own size
			for (int i = 0; i < c; i++) {
				double len = Math.hypot(dx[i], dy[i]);
				double cap = 2 * radius[i] + gap;
				if (len > cap) {
					dx[i] *= cap / len;
					dy[i] *= cap / len;
				}
				cx[i] += dx[i];
				cy[i] += dy[i];
			}
			// collision: push overlapping disks apart (a few relaxation passes)
			for (int pass = 0; pass < 3; pass++)
				separate(cx, cy, radius, gap);
		}
		// final clean-up so no disks overlap
		for (int pass = 0; pass < 50; pass++)
			if (!separate(cx, cy, radius, gap))
				break;
		// re-center
		double mx = 0, my = 0;
		for (int i = 0; i < c; i++) {
			mx += cx[i];
			my += cy[i];
		}
		for (int i = 0; i < c; i++) {
			cx[i] -= mx / c;
			cy[i] -= my / c;
		}
	}

	/** One pass pushing overlapping disks apart; returns true if anything moved. */
	private static boolean separate(double[] cx, double[] cy, double[] radius, double gap) {
		int c = cx.length;
		boolean moved = false;
		for (int i = 0; i < c; i++) {
			for (int j = i + 1; j < c; j++) {
				double vx = cx[j] - cx[i], vy = cy[j] - cy[i];
				double d = Math.hypot(vx, vy);
				double min = radius[i] + radius[j] + gap;
				if (d >= min)
					continue;
				moved = true;
				if (d < 1e-9) { // coincident: separate along a deterministic direction
					vx = Math.cos(i * 0.7 + j);
					vy = Math.sin(i * 0.7 + j);
					d = 1;
				}
				double push = (min - d) / 2 + 1e-6;
				cx[i] -= vx / d * push;
				cy[i] -= vy / d * push;
				cx[j] += vx / d * push;
				cy[j] += vy / d * push;
			}
		}
		return moved;
	}

	private static double[] toDouble(int[] v) {
		double[] d = new double[v.length];
		for (int i = 0; i < v.length; i++)
			d[i] = v[i];
		return d;
	}
}
