package ca.utoronto.tdccbr.mcode.internal.task;

import static org.cytoscape.view.presentation.property.BasicVisualLexicon.EDGE_BEND;
import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_X_LOCATION;
import static org.cytoscape.view.presentation.property.BasicVisualLexicon.NODE_Y_LOCATION;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.cytoscape.application.CyApplicationManager;
import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNode;
import org.cytoscape.model.CyTableUtil;
import org.cytoscape.property.CyProperty;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.CyNetworkViewManager;
import org.cytoscape.view.model.View;
import org.cytoscape.view.model.VisualProperty;
import org.cytoscape.view.presentation.RenderingEngineManager;
import org.cytoscape.view.presentation.property.values.Bend;
import org.cytoscape.view.presentation.property.values.BendFactory;
import org.cytoscape.view.presentation.property.values.Handle;
import org.cytoscape.view.presentation.property.values.HandleFactory;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.ObservableTask;
import org.cytoscape.work.ProvidesTitle;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.Tunable;
import org.cytoscape.work.json.JSONResult;
import org.cytoscape.work.undo.UndoSupport;
import org.cytoscape.work.util.BoundedDouble;
import org.cytoscape.work.util.BoundedInteger;
import org.cytoscape.work.util.ListSingleSelection;

import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingParameters;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingProgress;
import ca.utoronto.tdccbr.mcode.internal.bundling.BundlingResult;
import ca.utoronto.tdccbr.mcode.internal.bundling.ForceDirectedEdgeBundler;
import ca.utoronto.tdccbr.mcode.internal.layout.NodeClusterMap;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;

/**
 * Bundles the edges of a network view with force-directed edge bundling and writes the result as
 * edge bend bypasses (the same mechanism as the Edge Bend Editor, cleared by
 * Layout &rarr; Clear All Edge Bends).
 * <p>
 * When MCODE clusters are available for the network (or are given explicitly), edges inside a
 * cluster are left straight and only edges connecting the same pair of clusters attract each other,
 * which is what makes bundling fast on large networks.
 */
public class BundleEdgesTask extends AbstractTask implements ObservableTask {

	public static final String SCOPE_ALL = "All edges";
	public static final String SCOPE_SELECTED_EDGES = "Selected edges only";
	public static final String SCOPE_SELECTED_NODES = "Edges between selected nodes";

	/** Cytoscape's default render thresholds (see DingGraphLOD); overridden by cytoscape3.props. */
	private static final int DEFAULT_COARSE_DETAIL_THRESHOLD = 8000;
	private static final int DEFAULT_EDGE_ARROW_THRESHOLD = 1200;
	private static final String DING_RENDERER_ID = "org.cytoscape.ding";
	private static final String FORCE_HIGH_DETAIL_VP_ID = "NETWORK_FORCE_HIGH_DETAIL";

	@Tunable(
			description = "Network",
			longDescription = "The network whose view is to be bundled; the current network if not specified.",
			exampleStringValue = "current",
			context = "nogui"
	)
	public CyNetwork network;

	@Tunable(
			description = "Edges to bundle:",
			longDescription = "Which edges to bundle: '" + SCOPE_ALL + "', '" + SCOPE_SELECTED_EDGES + "' or '"
					+ SCOPE_SELECTED_NODES + "'.",
			exampleStringValue = SCOPE_ALL,
			groups = { "Scope" },
			gravity = 1.0
	)
	public ListSingleSelection<String> scope = new ListSingleSelection<>(SCOPE_ALL, SCOPE_SELECTED_EDGES,
			SCOPE_SELECTED_NODES);

	@Tunable(
			description = "Use MCODE clusters:",
			longDescription = "If an MCODE result exists for the network, leave edges inside a cluster straight and "
					+ "bundle only edges that connect the same pair of clusters. Much faster on large networks.",
			exampleStringValue = "true",
			tooltip = "Requires a previous MCODE analysis of this network.",
			groups = { "Scope" },
			gravity = 2.0
	)
	public boolean useClusters = true;

	@Tunable(
			description = "Compatibility threshold:",
			longDescription = "Minimum geometric compatibility (0 to 1) for two edges to attract each other. "
					+ "Lower values bundle more.",
			exampleStringValue = "0.6",
			groups = { "Bundling" },
			gravity = 10.0
	)
	public BoundedDouble threshold = new BoundedDouble(0.0, BundlingParameters.DEFAULT_COMPATIBILITY_THRESHOLD, 1.0,
			false, false);

	@Tunable(
			description = "Edge stiffness (K):",
			longDescription = "Global spring constant. Higher values keep edges straighter.",
			exampleStringValue = "0.1",
			groups = { "Bundling" },
			gravity = 11.0
	)
	public double stiffness = BundlingParameters.DEFAULT_STIFFNESS;

	@Tunable(
			description = "Step size:",
			longDescription = "Initial step size, as a fraction of the drawing extent; halved every cycle.",
			exampleStringValue = "0.04",
			groups = { "Bundling" },
			gravity = 12.0
	)
	public BoundedDouble stepSize = new BoundedDouble(0.001, BundlingParameters.DEFAULT_STEP_SIZE, 1.0, false, false);

	@Tunable(
			description = "Cycles:",
			longDescription = "Number of refinement cycles; subdivision points double every cycle.",
			exampleStringValue = "6",
			groups = { "Bundling" },
			gravity = 13.0
	)
	public BoundedInteger cycles = new BoundedInteger(1, BundlingParameters.DEFAULT_CYCLES, 10, false, false);

	@Tunable(
			description = "Iterations in first cycle:",
			longDescription = "Simulation iterations in the first cycle; reduced by a third every cycle.",
			exampleStringValue = "50",
			groups = { "Bundling" },
			gravity = 14.0
	)
	public BoundedInteger iterations = new BoundedInteger(1, BundlingParameters.DEFAULT_ITERATIONS, 1000, false,
			false);

	@Tunable(
			description = "Max. partners per edge:",
			longDescription = "Each edge interacts with at most this many of its most compatible edges. "
					+ "Bounds time and memory on very large networks.",
			exampleStringValue = "100",
			groups = { "Bundling" },
			gravity = 15.0
	)
	public BoundedInteger maxPartners = new BoundedInteger(1, BundlingParameters.DEFAULT_MAX_PARTNERS, 100_000,
			false, false);

	@Tunable(
			description = "Smoothing:",
			longDescription = "Gaussian smoothing of the bundled edges, 0 (none) to 1.",
			exampleStringValue = "0.0",
			groups = { "Bundling" },
			gravity = 16.0
	)
	public BoundedDouble smoothing = new BoundedDouble(0.0, BundlingParameters.DEFAULT_SMOOTHING, 1.0, false, false);

	@Tunable(
			description = "Handles per edge:",
			longDescription = "Number of edge bend handles written per bundled edge.",
			exampleStringValue = "10",
			groups = { "Output" },
			gravity = 20.0
	)
	public BoundedInteger handles = new BoundedInteger(1, 10, 64, false, false);

	@Tunable(
			description = "Show graphics details for this view:",
			longDescription = "Cytoscape hides edge bends on large views unless graphics details are forced on. "
					+ "When true, the bundled view is switched to 'Always Show Graphics Details' if it is large "
					+ "enough to need it.",
			exampleStringValue = "true",
			tooltip = "Same as View > Always Show Graphics Details, for this view only.",
			groups = { "Output" },
			gravity = 21.0
	)
	public boolean forceHighDetail = true;

	private final CyNetworkView presetView;
	private final NodeClusterMap presetClusters;
	private final MCODEResultsManager resultsMgr;
	private final CyServiceRegistrar registrar;

	private int bundledEdges;
	private int straightEdges;
	private long compatiblePairs;
	private long millis;
	private boolean usedClusters;

	/**
	 * @param view the view to bundle, or null to resolve it from the {@code network} tunable or the
	 *        current network (command mode)
	 * @param clusters explicit cluster assignment (used when {@code useClusters} is on), or null to look
	 *        up the latest MCODE result instead
	 */
	public BundleEdgesTask(CyNetworkView view, NodeClusterMap clusters, MCODEResultsManager resultsMgr,
			CyServiceRegistrar registrar) {
		this.presetView = view;
		this.presetClusters = clusters;
		this.resultsMgr = resultsMgr;
		this.registrar = registrar;
	}

	@ProvidesTitle
	public String getTitle() {
		return "Bundle Edges";
	}

	@Override
	public void run(TaskMonitor tm) throws Exception {
		tm.setTitle("Bundle Edges (MCODE)");
		long start = System.currentTimeMillis();

		CyNetworkView view = resolveView();
		CyNetwork net = view.getModel();

		// --- edges in scope -----------------------------------------------------------------
		tm.setStatusMessage("Collecting edges...");
		List<View<CyEdge>> edgeViews = collectEdgeViews(view);
		if (edgeViews.size() < 2) {
			tm.showMessage(TaskMonitor.Level.WARN, "Fewer than two edges to bundle.");
			return;
		}

		// --- clusters --------------------------------------------------------------------------
		NodeClusterMap clusters = null;
		if (useClusters)
			clusters = presetClusters != null ? presetClusters : findLatestResultClusters(net);
		usedClusters = clusters != null;

		// --- geometry --------------------------------------------------------------------------
		List<View<CyEdge>> toBundle = new ArrayList<>(edgeViews.size());
		List<View<CyEdge>> toStraighten = new ArrayList<>();
		for (View<CyEdge> ev : edgeViews) {
			if (clusters != null && clusters.isIntraCluster(ev.getModel()))
				toStraighten.add(ev);
			else
				toBundle.add(ev);
		}
		int n = toBundle.size();
		double[] x0 = new double[n], y0 = new double[n], x1 = new double[n], y1 = new double[n];
		int[] buckets = clusters != null ? new int[n] : null;
		for (int i = 0; i < n; i++) {
			CyEdge edge = toBundle.get(i).getModel();
			View<CyNode> src = view.getNodeView(edge.getSource());
			View<CyNode> tgt = view.getNodeView(edge.getTarget());
			x0[i] = src.getVisualProperty(NODE_X_LOCATION);
			y0[i] = src.getVisualProperty(NODE_Y_LOCATION);
			x1[i] = tgt.getVisualProperty(NODE_X_LOCATION);
			y1[i] = tgt.getVisualProperty(NODE_Y_LOCATION);
			if (buckets != null)
				buckets[i] = clusters.bucketOf(edge);
		}

		// --- bundle ----------------------------------------------------------------------------
		BundlingParameters params = BundlingParameters.builder()
				.stiffness(stiffness)
				.stepSize(stepSize.getValue())
				.cycles(cycles.getValue())
				.iterations(iterations.getValue())
				.compatibilityThreshold(threshold.getValue())
				.maxPartners(maxPartners.getValue())
				.smoothing(smoothing.getValue())
				.build();
		BundlingResult result = new ForceDirectedEdgeBundler(params).bundle(x0, y0, x1, y1, buckets,
				new BundlingProgress() {
					@Override
					public boolean isCancelled() {
						return cancelled;
					}

					@Override
					public void report(double fraction, String status) {
						tm.setProgress(0.9 * fraction);
						tm.setStatusMessage(status);
					}
				});
		if (cancelled || result.isCancelled())
			return;

		// --- write bends -----------------------------------------------------------------------
		tm.setStatusMessage("Creating edge bends...");
		HandleFactory handleFactory = registrar.getService(HandleFactory.class);
		BendFactory bendFactory = registrar.getService(BendFactory.class);
		Map<View<CyEdge>, Bend> before = new HashMap<>(edgeViews.size());
		Map<View<CyEdge>, Bend> after = new HashMap<>(edgeViews.size());
		int interior = handles.getValue();

		for (int i = 0; i < n; i++) {
			if (cancelled)
				return;
			View<CyEdge> ev = toBundle.get(i);
			double[][] pts = result.resampled(i, interior);
			Bend bend = bendFactory.createBend();
			for (int k = 1; k <= interior; k++) {
				Handle h = handleFactory.createHandle(view, ev, pts[0][k], pts[1][k]);
				bend.insertHandleAt(k - 1, h);
			}
			before.put(ev, ev.isValueLocked(EDGE_BEND) ? ev.getVisualProperty(EDGE_BEND) : null);
			after.put(ev, bend);
			ev.setLockedValue(EDGE_BEND, bend);
			if (i % 1000 == 0)
				tm.setProgress(0.9 + 0.1 * i / n);
		}
		for (View<CyEdge> ev : toStraighten) {
			before.put(ev, ev.isValueLocked(EDGE_BEND) ? ev.getVisualProperty(EDGE_BEND) : null);
			after.put(ev, null);
			ev.clearValueLock(EDGE_BEND);
		}

		// --- graphics detail ---------------------------------------------------------------------
		VisualProperty<Boolean> hdVp = null;
		Boolean hdBefore = null, hdAfter = null;
		if (forceHighDetail && needsHighDetail(view)) {
			hdVp = highDetailProperty(view);
			if (hdVp != null) {
				hdBefore = view.isValueLocked(hdVp) ? view.getVisualProperty(hdVp) : null;
				hdAfter = Boolean.TRUE;
				view.setLockedValue(hdVp, hdAfter);
			}
		}

		UndoSupport undo = registrar.getService(UndoSupport.class);
		if (undo != null)
			undo.postEdit(new BundleEdgesEdit(view, before, after, hdVp, hdBefore, hdAfter));

		view.updateView();

		bundledEdges = n;
		straightEdges = toStraighten.size();
		compatiblePairs = result.compatiblePairs();
		millis = System.currentTimeMillis() - start;
		tm.setProgress(1.0);
		tm.setStatusMessage("Bundled " + bundledEdges + " edges (" + compatiblePairs + " compatible pairs) in "
				+ millis + " ms.");
	}

	// ---------------------------------------------------------------------------------------------

	private CyNetworkView resolveView() {
		if (presetView != null)
			return presetView;
		var appMgr = registrar.getService(CyApplicationManager.class);
		CyNetwork net = network != null ? network : appMgr.getCurrentNetwork();
		if (net == null)
			throw new IllegalArgumentException("There is no current network.");
		CyNetworkView current = appMgr.getCurrentNetworkView();
		if (current != null && current.getModel().equals(net))
			return current;
		Collection<CyNetworkView> views = registrar.getService(CyNetworkViewManager.class).getNetworkViews(net);
		if (views.isEmpty())
			throw new IllegalArgumentException("The network has no view.");
		return views.iterator().next();
	}

	private List<View<CyEdge>> collectEdgeViews(CyNetworkView view) {
		CyNetwork net = view.getModel();
		String s = scope.getSelectedValue();
		Collection<CyEdge> edges;
		if (SCOPE_SELECTED_EDGES.equals(s)) {
			edges = CyTableUtil.getEdgesInState(net, CyNetwork.SELECTED, true);
		} else if (SCOPE_SELECTED_NODES.equals(s)) {
			Set<CyNode> selected = new HashSet<>(CyTableUtil.getNodesInState(net, CyNetwork.SELECTED, true));
			edges = new ArrayList<>();
			for (CyEdge e : net.getEdgeList())
				if (selected.contains(e.getSource()) && selected.contains(e.getTarget()))
					edges.add(e);
		} else {
			edges = net.getEdgeList();
		}
		List<View<CyEdge>> views = new ArrayList<>(edges.size());
		for (CyEdge e : edges) {
			if (e.getSource().equals(e.getTarget()))
				continue; // self-loops keep their default rendering
			View<CyEdge> ev = view.getEdgeView(e);
			if (ev != null)
				views.add(ev);
		}
		return views;
	}

	private NodeClusterMap findLatestResultClusters(CyNetwork net) {
		if (resultsMgr == null)
			return null;
		MCODEResult latest = null;
		for (Integer id : resultsMgr.getNetworkResults(net.getSUID())) {
			MCODEResult res = resultsMgr.getResult(id);
			if (res != null && !res.isStale() && (latest == null || res.getId() > latest.getId()))
				latest = res;
		}
		if (latest == null)
			return null;
		NodeClusterMap map = NodeClusterMap.fromResult(latest);
		return map.clusterCount() > 0 ? map : null;
	}

	/** True when the whole view exceeds the default level-of-detail thresholds that hide edge bends. */
	private boolean needsHighDetail(CyNetworkView view) {
		int coarse = DEFAULT_COARSE_DETAIL_THRESHOLD, arrows = DEFAULT_EDGE_ARROW_THRESHOLD;
		try {
			@SuppressWarnings("unchecked")
			CyProperty<Properties> props = registrar.getService(CyProperty.class, "(cyPropertyName=cytoscape3.props)");
			if (props != null && props.getProperties() != null) {
				coarse = parseInt(props.getProperties().getProperty("render.coarseDetailThreshold"), coarse);
				arrows = parseInt(props.getProperties().getProperty("render.edgeArrowThreshold"), arrows);
			}
		} catch (Exception e) {
			// keep defaults
		}
		int nodes = view.getModel().getNodeCount(), edges = view.getModel().getEdgeCount();
		return nodes + edges >= coarse || edges >= arrows;
	}

	@SuppressWarnings("unchecked")
	private VisualProperty<Boolean> highDetailProperty(CyNetworkView view) {
		if (!DING_RENDERER_ID.equals(view.getRendererId()))
			return null;
		var lexicon = registrar.getService(RenderingEngineManager.class).getDefaultVisualLexicon();
		VisualProperty<?> vp = lexicon.lookup(CyNetwork.class, FORCE_HIGH_DETAIL_VP_ID);
		return vp != null && vp.getRange().getType() == Boolean.class ? (VisualProperty<Boolean>) vp : null;
	}

	private static int parseInt(String s, int def) {
		try {
			return s == null ? def : Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}

	// --- results ----------------------------------------------------------------------------------

	@Override
	@SuppressWarnings("unchecked")
	public <R> R getResults(Class<? extends R> type) {
		String json = "{ \"bundledEdges\": " + bundledEdges + ", \"straightEdges\": " + straightEdges
				+ ", \"compatiblePairs\": " + compatiblePairs + ", \"usedClusters\": " + usedClusters
				+ ", \"millis\": " + millis + " }";
		if (type == String.class)
			return (R) ("Bundled " + bundledEdges + " edges, left " + straightEdges + " intra-cluster edges straight, "
					+ compatiblePairs + " compatible pairs, " + millis + " ms");
		if (type == JSONResult.class) {
			JSONResult res = () -> json;
			return (R) res;
		}
		return null;
	}

	@Override
	public List<Class<?>> getResultClasses() {
		return Arrays.asList(String.class, JSONResult.class);
	}
}
