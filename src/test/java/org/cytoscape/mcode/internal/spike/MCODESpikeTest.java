package org.cytoscape.mcode.internal.spike;

import static org.junit.Assume.assumeTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.cytoscape.application.CyApplicationManager;
import org.cytoscape.application.swing.CySwingApplication;
import org.cytoscape.ding.NetworkViewTestSupport;
import org.cytoscape.mcode.internal.AbstractMCODETest;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNetworkManager;
import org.cytoscape.model.CyNode;
import org.cytoscape.util.swing.FileUtil;
import org.cytoscape.view.model.CyNetworkViewManager;
import org.cytoscape.view.vizmap.VisualMappingFunctionFactory;
import org.cytoscape.view.vizmap.VisualMappingManager;
import org.cytoscape.view.vizmap.VisualStyleFactory;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import ca.utoronto.tdccbr.mcode.internal.model.MCODECluster;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEParameters;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;
import ca.utoronto.tdccbr.mcode.internal.util.MCODEUtil;

/**
 * Timing and coverage spike: runs MCODE with default parameters (fluff off) on synthetic hairballs.
 * Skipped unless {@code -Dmcode.spike=true} is given, because it takes minutes.
 */
public class MCODESpikeTest extends AbstractMCODETest {

	@Mock CyApplicationManager appMgr;
	@Mock CyNetworkManager netMgr;
	@Mock CyNetworkViewManager netViewMgr;
	@Mock VisualMappingManager vmMgr;
	@Mock VisualStyleFactory styleFactory;
	@Mock VisualMappingFunctionFactory vmfFactory;
	@Mock CySwingApplication swingApp;
	@Mock FileUtil fileUtil;

	@Before
	public void setUp() {
		assumeTrue(Boolean.getBoolean("mcode.spike"));
		MockitoAnnotations.initMocks(this);
		NetworkViewTestSupport support = new NetworkViewTestSupport();
		mcodeUtil = new MCODEUtil(support.getNetworkViewFactory(), support.getRootNetworkFactory(), appMgr, netMgr,
				netViewMgr, styleFactory, vmMgr, swingApp, vmfFactory, vmfFactory, fileUtil);
		resultsMgr = new MCODEResultsManager(mcodeUtil);
	}

	@Test
	public void timeDefaultMCODEOnHairballs() {
		int[][] specs = {
				{ 30, 20, 400, 6_000, 70 },
				{ 100, 30, 2000, 20_000, 60 },
				{ 200, 40, 2000, 50_000, 60 },
		};
		System.out.println("cores=" + Runtime.getRuntime().availableProcessors());
		for (int[] sp : specs) {
			HairballGenerator.Graph g = HairballGenerator.generate(sp[0], sp[1], sp[2], sp[4] / 100.0, sp[3], 42);
			CyNetwork net = netViewTestSupport.getNetwork();
			long t0 = System.nanoTime();
			List<CyNode> nodes = g.populate(net);
			long buildMs = (System.nanoTime() - t0) / 1_000_000;

			MCODEParameters params = new MCODEParameters();
			params.setFluff(false);
			t0 = System.nanoTime();
			List<MCODECluster> clusters = findClusters(net, params);
			long mcodeMs = (System.nanoTime() - t0) / 1_000_000;

			Set<Long> covered = new HashSet<>();
			int largest = 0;
			for (MCODECluster c : clusters) {
				covered.addAll(c.getNodes());
				largest = Math.max(largest, c.getNodes().size());
			}
			System.out.printf(Locale.ROOT,
					"%6d nodes %7d edges (planted %d x %d): build=%5d ms  score=%6d ms  find=%6d ms  total=%6d ms  clusters=%4d  covered=%5d (%.0f%%)  largest=%d%n",
					net.getNodeCount(), net.getEdgeCount(), sp[0], sp[1], buildMs, alg.getLastScoreTime(),
					alg.getLastFindTime(), mcodeMs, clusters.size(), covered.size(),
					100.0 * covered.size() / net.getNodeCount(), largest);

			// Bundling with the clusters MCODE actually found (not the planted ones)
			int[] clusterOf = new int[g.nodeCount];
			java.util.Arrays.fill(clusterOf, -1);
			Map<Long, Integer> indexOf = new HashMap<>();
			for (int i = 0; i < nodes.size(); i++)
				indexOf.put(nodes.get(i).getSUID(), i);
			for (int c = 0; c < clusters.size(); c++)
				for (Long suid : clusters.get(c).getNodes())
					clusterOf[indexOf.get(suid)] = c;
			HairballGenerator.Graph mg = new HairballGenerator.Graph(g.nodeCount, clusterOf, clusters.size(),
					g.edgeSource, g.edgeTarget);
			FdebSpike fdeb = FdebSpike.interClusterEdges(mg, HairballGenerator.clusterLayout(mg, 7));
			String label = String.format(Locale.ROOT, "MCODE-clusters %dn/%de", g.nodeCount, g.edgeCount());
			if (fdeb.n > 100_000) {
				FdebSpike.run(label, fdeb, 0.6, true, 100);
				FdebSpike.run(label, fdeb, 0.6, true, 300);
			} else {
				FdebSpike.run(label, fdeb, 0.6, true);
				FdebSpike.run(label, fdeb, 0.6, true, 100);
			}
		}
	}
}
