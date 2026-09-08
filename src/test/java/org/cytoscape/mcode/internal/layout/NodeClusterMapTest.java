package org.cytoscape.mcode.internal.layout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNode;
import org.cytoscape.model.NetworkTestSupport;
import org.junit.Before;
import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.layout.NodeClusterMap;

public class NodeClusterMapTest {

	private CyNetwork net;
	private CyNode a, b, c, d, e; // a,b in cluster 0; c,d in cluster 1; e unclustered
	private NodeClusterMap map;

	@Before
	public void setUp() {
		net = new NetworkTestSupport().getNetwork();
		a = net.addNode(); b = net.addNode(); c = net.addNode(); d = net.addNode(); e = net.addNode();
		Map<Long, Integer> m = new HashMap<>();
		m.put(a.getSUID(), 0); m.put(b.getSUID(), 0);
		m.put(c.getSUID(), 1); m.put(d.getSUID(), 1);
		map = new NodeClusterMap(m, 2);
	}

	@Test
	public void clusterLookup() {
		assertEquals(2, map.clusterCount());
		assertEquals(4, map.coveredNodeCount());
		assertEquals(0, map.clusterOf(a));
		assertEquals(1, map.clusterOf(d));
		assertEquals(NodeClusterMap.NONE, map.clusterOf(e));
	}

	@Test
	public void intraClusterEdges() {
		assertTrue(map.isIntraCluster(net.addEdge(a, b, false)));
		assertFalse(map.isIntraCluster(net.addEdge(a, c, false)));
		assertFalse(map.isIntraCluster(net.addEdge(e, a, false)));
		// two unclustered nodes are not "in the same cluster"
		CyNode f = net.addNode();
		assertFalse(map.isIntraCluster(net.addEdge(e, f, false)));
	}

	@Test
	public void bucketsGroupEdgesByUnorderedClusterPair() {
		CyEdge ac = net.addEdge(a, c, false), db = net.addEdge(d, b, false);
		CyEdge ae = net.addEdge(a, e, false), eb = net.addEdge(e, b, false);
		CyEdge ce = net.addEdge(c, e, false);
		assertEquals(map.bucketOf(ac), map.bucketOf(db)); // 0-1 and 1-0
		assertEquals(map.bucketOf(ae), map.bucketOf(eb)); // 0-none and none-0
		assertNotEquals(map.bucketOf(ac), map.bucketOf(ae));
		assertNotEquals(map.bucketOf(ae), map.bucketOf(ce));
	}
}
