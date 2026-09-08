package ca.utoronto.tdccbr.mcode.internal.layout;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNode;

import ca.utoronto.tdccbr.mcode.internal.model.MCODECluster;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;

/**
 * Assignment of nodes to disjoint clusters, used by the cluster layout and by the edge bundler
 * (edges are bucketed by the pair of clusters they connect; intra-cluster edges are not bundled).
 * Nodes that belong to no cluster have index {@link #NONE}.
 */
public final class NodeClusterMap {

	public static final int NONE = -1;

	private final Map<Long, Integer> clusterOf;
	private final int clusterCount;

	public NodeClusterMap(Map<Long, Integer> clusterOfNodeSuid, int clusterCount) {
		this.clusterOf = Collections.unmodifiableMap(new HashMap<>(clusterOfNodeSuid));
		this.clusterCount = clusterCount;
	}

	/** Clusters in rank order; a node listed in more than one cluster keeps the first (best ranked). */
	public static NodeClusterMap fromResult(MCODEResult result) {
		Map<Long, Integer> map = new HashMap<>();
		List<MCODECluster> clusters = result.getClusters();
		int index = 0;
		for (MCODECluster c : clusters) {
			if (c.isDisposed())
				continue;
			for (Long suid : c.getNodes())
				map.putIfAbsent(suid, index);
			index++;
		}
		return new NodeClusterMap(map, index);
	}

	public int clusterCount() {
		return clusterCount;
	}

	/** Number of nodes assigned to some cluster. */
	public int coveredNodeCount() {
		return clusterOf.size();
	}

	public int clusterOf(CyNode node) {
		return clusterOf(node.getSUID());
	}

	public int clusterOf(Long nodeSuid) {
		Integer c = clusterOf.get(nodeSuid);
		return c == null ? NONE : c;
	}

	/** True when both end points are in the same cluster (not for unclustered end points). */
	public boolean isIntraCluster(CyEdge edge) {
		int a = clusterOf(edge.getSource());
		return a != NONE && a == clusterOf(edge.getTarget());
	}

	/**
	 * Bucket id for bundling: edges connecting the same (unordered) pair of clusters share a bucket,
	 * with "no cluster" treated as one extra cluster.
	 */
	public int bucketOf(CyEdge edge) {
		int a = clusterOf(edge.getSource()) + 1, b = clusterOf(edge.getTarget()) + 1;
		return Math.min(a, b) * (clusterCount + 1) + Math.max(a, b);
	}
}
