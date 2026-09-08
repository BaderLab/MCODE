package ca.utoronto.tdccbr.mcode.internal.layout;

import java.util.Collection;

import org.cytoscape.application.CyApplicationManager;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.task.NetworkViewTaskFactory;
import org.cytoscape.view.layout.CyLayoutAlgorithm;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.CyNetworkViewManager;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.ContainsTunables;
import org.cytoscape.work.ProvidesTitle;
import org.cytoscape.work.TaskFactory;
import org.cytoscape.work.TaskIterator;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.Tunable;

/**
 * Exposes {@link ClusterLayoutAlgorithm} as a Layout &rarr; MCODE menu item (with the layout options
 * as a dialog) and as the {@code mcode layout} command.
 */
public class ClusterLayoutTaskFactory implements NetworkViewTaskFactory, TaskFactory {

	private final ClusterLayoutAlgorithm algorithm;
	private final CyServiceRegistrar registrar;

	public ClusterLayoutTaskFactory(ClusterLayoutAlgorithm algorithm, CyServiceRegistrar registrar) {
		this.algorithm = algorithm;
		this.registrar = registrar;
	}

	@Override
	public TaskIterator createTaskIterator(CyNetworkView view) {
		return new TaskIterator(new SetupTask(view));
	}

	@Override
	public boolean isReady(CyNetworkView view) {
		return view != null && view.getModel().getNodeCount() > 0;
	}

	@Override
	public TaskIterator createTaskIterator() {
		return new TaskIterator(new SetupTask(null));
	}

	@Override
	public boolean isReady() {
		return true;
	}

	/** Collects the options, then queues the algorithm's tasks. */
	public class SetupTask extends AbstractTask {

		@Tunable(
				description = "Network",
				longDescription = "The network to lay out; the current network if not specified.",
				exampleStringValue = "current",
				context = "nogui"
		)
		public CyNetwork network;

		@Tunable(
				description = "Cluster column",
				longDescription = "Name of a node column whose values identify the clusters. When empty, the latest "
						+ "MCODE result of the network is used (or MCODE is run first).",
				exampleStringValue = "",
				context = "nogui"
		)
		public String clusterColumn;

		@ContainsTunables
		public ClusterLayoutContext context = new ClusterLayoutContext();

		private final CyNetworkView presetView;

		SetupTask(CyNetworkView view) {
			this.presetView = view;
		}

		@ProvidesTitle
		public String getTitle() {
			return ClusterLayoutAlgorithm.DISPLAY_NAME;
		}

		@Override
		public void run(TaskMonitor tm) throws Exception {
			CyNetworkView view = presetView != null ? presetView : resolveView();
			String attr = clusterColumn != null && !clusterColumn.isBlank() ? clusterColumn : null;
			insertTasksAfterCurrentTask(algorithm.createTaskIterator(view, context, CyLayoutAlgorithm.ALL_NODE_VIEWS, attr));
		}

		private CyNetworkView resolveView() {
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
	}
}
