package ca.utoronto.tdccbr.mcode.internal.task;

import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.task.NetworkViewTaskFactory;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.work.TaskFactory;
import org.cytoscape.work.TaskIterator;

import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;

/**
 * Creates {@link BundleEdgesTask}s, both for the Layout menu (with a network view) and for the
 * {@code mcode bundle} command (view resolved from the task's tunables).
 */
public class BundleEdgesTaskFactory implements NetworkViewTaskFactory, TaskFactory {

	private final MCODEResultsManager resultsMgr;
	private final CyServiceRegistrar registrar;

	public BundleEdgesTaskFactory(MCODEResultsManager resultsMgr, CyServiceRegistrar registrar) {
		this.resultsMgr = resultsMgr;
		this.registrar = registrar;
	}

	@Override
	public TaskIterator createTaskIterator(CyNetworkView view) {
		return new TaskIterator(new BundleEdgesTask(view, null, resultsMgr, registrar));
	}

	@Override
	public boolean isReady(CyNetworkView view) {
		return view != null && view.getModel().getEdgeCount() > 1;
	}

	@Override
	public TaskIterator createTaskIterator() {
		return new TaskIterator(new BundleEdgesTask(null, null, resultsMgr, registrar));
	}

	@Override
	public boolean isReady() {
		return true;
	}
}
