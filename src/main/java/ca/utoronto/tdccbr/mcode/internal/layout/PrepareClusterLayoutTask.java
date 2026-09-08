package ca.utoronto.tdccbr.mcode.internal.layout;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.cytoscape.model.CyColumn;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNode;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.View;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.undo.UndoSupport;

import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutTask.Clusters;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;
import ca.utoronto.tdccbr.mcode.internal.task.BundleEdgesAfterLayoutTask;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEAnalyzeCommandTask;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEAnalyzeCommandTaskFactory;

/**
 * First task of the cluster layout: decides where the clusters come from and queues the remaining
 * tasks. Order of execution after this task: [MCODE analysis, if needed] &rarr; layout &rarr;
 * [edge bundling, if requested].
 * <p>
 * Cluster sources, in priority order: a node column named by the layout attribute; the latest
 * non-stale MCODE result of the network; a new MCODE run with default parameters (fluff off).
 */
public class PrepareClusterLayoutTask extends AbstractTask {

	private final String displayName;
	private final CyNetworkView view;
	private final Set<View<CyNode>> nodesToLayOut;
	private final String layoutAttribute;
	private final ClusterLayoutContext context;
	private final MCODEResultsManager resultsMgr;
	private final MCODEAnalyzeCommandTaskFactory analyzeFactory;
	private final CyServiceRegistrar registrar;
	private final UndoSupport undo;
	private final MCODEResult presetResult;

	public PrepareClusterLayoutTask(String displayName, CyNetworkView view, Set<View<CyNode>> nodesToLayOut,
			String layoutAttribute, ClusterLayoutContext context, MCODEResultsManager resultsMgr,
			MCODEAnalyzeCommandTaskFactory analyzeFactory, CyServiceRegistrar registrar, UndoSupport undo) {
		this(displayName, view, nodesToLayOut, layoutAttribute, context, resultsMgr, analyzeFactory, registrar, undo,
				null);
	}

	/**
	 * @param presetResult when not null, the clusters of this MCODE result are used, regardless of the
	 *        layout attribute or of newer results
	 */
	public PrepareClusterLayoutTask(String displayName, CyNetworkView view, Set<View<CyNode>> nodesToLayOut,
			String layoutAttribute, ClusterLayoutContext context, MCODEResultsManager resultsMgr,
			MCODEAnalyzeCommandTaskFactory analyzeFactory, CyServiceRegistrar registrar, UndoSupport undo,
			MCODEResult presetResult) {
		this.presetResult = presetResult;
		this.displayName = displayName;
		this.view = view;
		this.nodesToLayOut = nodesToLayOut;
		this.layoutAttribute = layoutAttribute;
		this.context = context;
		this.resultsMgr = resultsMgr;
		this.analyzeFactory = analyzeFactory;
		this.registrar = registrar;
		this.undo = undo;
	}

	@Override
	public void run(TaskMonitor tm) throws Exception {
		tm.setTitle(displayName);
		CyNetwork net = view.getModel();

		boolean useColumn = presetResult == null && layoutAttribute != null && !layoutAttribute.isBlank()
				&& net.getDefaultNodeTable().getColumn(layoutAttribute) != null;
		boolean needMCODE = presetResult == null && !useColumn && findLatestResult(net) == null && context.runMCODE
				&& analyzeFactory != null;

		// Queue in reverse: the task inserted last runs first.
		ClusterLayoutTask layout = new ClusterLayoutTask(displayName, view, nodesToLayOut, layoutAttribute, undo,
				context, () -> resolveClusters(net, useColumn));
		if (context.bundleEdges)
			insertTasksAfterCurrentTask(new BundleEdgesAfterLayoutTask(view,
					() -> layout.getClusters() != null ? layout.getClusters().map() : null, resultsMgr, registrar));
		insertTasksAfterCurrentTask(layout);
		if (needMCODE) {
			tm.setStatusMessage("No MCODE result for this network; running MCODE first...");
			MCODEAnalyzeCommandTask analyze = analyzeFactory.createTask();
			analyze.params.setNetwork(net);
			analyze.params.setFluff(false);
			insertTasksAfterCurrentTask(analyze);
		}
	}

	private Clusters resolveClusters(CyNetwork net, boolean useColumn) {
		if (presetResult != null)
			return new Clusters(NodeClusterMap.fromResult(presetResult), presetResult);
		if (useColumn)
			return new Clusters(fromColumn(net, layoutAttribute), null);
		MCODEResult res = findLatestResult(net);
		if (res == null)
			return new Clusters(new NodeClusterMap(Map.of(), 0), null);
		return new Clusters(NodeClusterMap.fromResult(res), res);
	}

	private MCODEResult findLatestResult(CyNetwork net) {
		if (resultsMgr == null)
			return null;
		MCODEResult latest = null;
		for (Integer id : resultsMgr.getNetworkResults(net.getSUID())) {
			MCODEResult res = resultsMgr.getResult(id);
			if (res != null && !res.isStale() && !res.getClusters().isEmpty()
					&& (latest == null || res.getId() > latest.getId()))
				latest = res;
		}
		return latest;
	}

	/** Distinct non-empty column values become clusters, numbered in sorted order of their text. */
	static NodeClusterMap fromColumn(CyNetwork net, String columnName) {
		CyColumn column = net.getDefaultNodeTable().getColumn(columnName);
		Map<String, Integer> indexOfValue = new TreeMap<>();
		Map<Long, String> valueOfNode = new HashMap<>();
		for (CyNode node : net.getNodeList()) {
			Object raw = net.getRow(node).getRaw(column.getName());
			if (raw == null)
				continue;
			String text = raw.toString().trim();
			if (text.isEmpty())
				continue;
			valueOfNode.put(node.getSUID(), text);
			indexOfValue.put(text, 0);
		}
		int i = 0;
		for (String key : indexOfValue.keySet())
			indexOfValue.put(key, i++);
		Map<Long, Integer> map = new HashMap<>();
		for (Map.Entry<Long, String> e : valueOfNode.entrySet())
			map.put(e.getKey(), indexOfValue.get(e.getValue()));
		return new NodeClusterMap(map, indexOfValue.size());
	}
}
