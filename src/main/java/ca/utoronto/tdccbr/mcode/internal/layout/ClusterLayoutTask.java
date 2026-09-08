package ca.utoronto.tdccbr.mcode.internal.layout;

import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_HEIGHT;
import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_WIDTH;
import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_X_LOCATION;
import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_Y_LOCATION;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.cytoscape.model.CyColumn;
import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNode;
import org.cytoscape.view.layout.AbstractLayoutTask;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.View;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.undo.UndoSupport;

import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;
import ca.utoronto.tdccbr.mcode.internal.util.MCODEUtil;

/**
 * Applies {@link ClusterLayoutModel} to a network view. The cluster assignment is resolved when the
 * task runs (through the supplier), so an MCODE analysis inserted before this task is taken into
 * account.
 */
public class ClusterLayoutTask extends AbstractLayoutTask {

	/** Cluster assignment plus, when it comes from MCODE, the result that produced it (may be null). */
	public record Clusters(NodeClusterMap map, MCODEResult result) {
	}

	private final ClusterLayoutContext context;
	private final Supplier<Clusters> clusterSource;
	private Clusters clusters;

	public ClusterLayoutTask(String displayName, CyNetworkView view, Set<View<CyNode>> nodesToLayOut,
			String layoutAttribute, UndoSupport undo, ClusterLayoutContext context, Supplier<Clusters> clusterSource) {
		super(displayName, view, nodesToLayOut, layoutAttribute, undo);
		this.context = context;
		this.clusterSource = clusterSource;
		// The base class would move the result back onto the previous centroid unconditionally. A view
		// whose coordinates were corrupted by an earlier layout (e.g. 1e76) would then stay corrupted for
		// every later layout, so we recenter ourselves and only onto a sane centroid.
		this.recenter = false;
	}

	/** Largest coordinate magnitude of a previous centroid we are willing to preserve. */
	private static final double MAX_SANE_COORDINATE = 1e7;

	/** The clusters that were used, available after the task ran. */
	public Clusters getClusters() {
		return clusters;
	}

	@Override
	protected void doLayout(TaskMonitor tm) {
		tm.setStatusMessage("Resolving clusters...");
		clusters = clusterSource.get();
		NodeClusterMap map = clusters != null && clusters.map() != null ? clusters.map()
				: new NodeClusterMap(Map.of(), 0);
		if (map.clusterCount() == 0)
			tm.showMessage(TaskMonitor.Level.WARN, "No clusters found; nodes are placed on a circle.");

		CyNetwork net = networkView.getModel();
		List<View<CyNode>> nodeViews = new ArrayList<>(nodesToLayOut);
		int n = nodeViews.size();
		Map<CyNode, Integer> index = new HashMap<>(n * 2);
		int[] clusterOf = new int[n];
		double[] size = new double[n];
		for (int i = 0; i < n; i++) {
			View<CyNode> nv = nodeViews.get(i);
			index.put(nv.getModel(), i);
			clusterOf[i] = map.clusterOf(nv.getModel());
			Double w = nv.getVisualProperty(NODE_WIDTH), h = nv.getVisualProperty(NODE_HEIGHT);
			size[i] = Math.max(w == null ? 0 : w, h == null ? 0 : h);
		}

		// edges among the nodes being laid out
		List<CyEdge> edges = net.getEdgeList();
		int[] src = new int[edges.size()], tgt = new int[edges.size()];
		int m = 0;
		for (CyEdge e : edges) {
			Integer a = index.get(e.getSource()), b = index.get(e.getTarget());
			if (a == null || b == null)
				continue;
			src[m] = a;
			tgt[m] = b;
			m++;
		}
		src = java.util.Arrays.copyOf(src, m);
		tgt = java.util.Arrays.copyOf(tgt, m);

		// ordering score: MCODE node score column when available, degree otherwise
		double[] score = null;
		if (clusters != null && clusters.result() != null) {
			String col = MCODEUtil.columnName(MCODEUtil.SCORE_ATTR, clusters.result());
			CyColumn column = net.getDefaultNodeTable().getColumn(col);
			if (column != null && Number.class.isAssignableFrom(column.getType())) {
				score = new double[n];
				for (int i = 0; i < n; i++) {
					Object v = net.getRow(nodeViews.get(i).getModel()).getRaw(col);
					score[i] = v instanceof Number num ? num.doubleValue() : 0;
				}
			}
		}

		// previous centroid, kept only when it is finite and reasonable
		double cx = 0, cy = 0;
		for (View<CyNode> nv : nodeViews) {
			cx += nv.getVisualProperty(NODE_X_LOCATION);
			cy += nv.getVisualProperty(NODE_Y_LOCATION);
		}
		cx /= Math.max(1, n);
		cy /= Math.max(1, n);
		if (!(Math.abs(cx) < MAX_SANE_COORDINATE && Math.abs(cy) < MAX_SANE_COORDINATE)) {
			cx = 0;
			cy = 0;
		}

		tm.setStatusMessage("Placing " + map.clusterCount() + " clusters and " + n + " nodes...");
		ClusterLayoutModel.Result result = ClusterLayoutModel.layout(clusterOf, map.clusterCount(), src, tgt, size,
				score, context.toOptions(), () -> cancelled);
		if (cancelled)
			return;

		for (int i = 0; i < n; i++) {
			View<CyNode> nv = nodeViews.get(i);
			nv.setVisualProperty(NODE_X_LOCATION, result.x[i] + cx);
			nv.setVisualProperty(NODE_Y_LOCATION, result.y[i] + cy);
		}
	}
}
