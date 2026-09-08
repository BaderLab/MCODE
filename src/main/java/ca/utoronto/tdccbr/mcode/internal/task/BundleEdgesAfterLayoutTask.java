package ca.utoronto.tdccbr.mcode.internal.task;

import java.util.function.Supplier;

import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.TaskMonitor;

import ca.utoronto.tdccbr.mcode.internal.layout.NodeClusterMap;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;

/**
 * Runs a {@link BundleEdgesTask} with default parameters and a given cluster assignment, without
 * exposing the bundler's tunables (which would otherwise pop up a second dialog when the task is
 * chained after a layout).
 */
public class BundleEdgesAfterLayoutTask extends AbstractTask {

	private final CyNetworkView view;
	private final Supplier<NodeClusterMap> clusters;
	private final MCODEResultsManager resultsMgr;
	private final CyServiceRegistrar registrar;
	private BundleEdgesTask delegate;

	public BundleEdgesAfterLayoutTask(CyNetworkView view, Supplier<NodeClusterMap> clusters,
			MCODEResultsManager resultsMgr, CyServiceRegistrar registrar) {
		this.view = view;
		this.clusters = clusters;
		this.resultsMgr = resultsMgr;
		this.registrar = registrar;
	}

	@Override
	public void run(TaskMonitor tm) throws Exception {
		delegate = new BundleEdgesTask(view, clusters.get(), resultsMgr, registrar);
		if (cancelled)
			return;
		delegate.run(tm);
	}

	@Override
	public void cancel() {
		super.cancel();
		if (delegate != null)
			delegate.cancel();
	}
}
