package ca.utoronto.tdccbr.mcode.internal.layout;

import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.view.layout.CyLayoutAlgorithm;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.ContainsTunables;
import org.cytoscape.work.ProvidesTitle;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.undo.UndoSupport;

import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;

/**
 * Runs the cluster layout for a given MCODE result after collecting the layout options. Because the
 * options are Tunables, executing this task through a {@code DialogTaskManager} shows the options
 * dialog first; the MCODE panel uses it for its "Apply Cluster Layout" item.
 */
public class ClusterLayoutOptionsTask extends AbstractTask {

	@ContainsTunables
	public ClusterLayoutContext context = new ClusterLayoutContext();

	private final CyNetworkView view;
	private final MCODEResult result;
	private final MCODEResultsManager resultsMgr;
	private final CyServiceRegistrar registrar;

	public ClusterLayoutOptionsTask(CyNetworkView view, MCODEResult result, MCODEResultsManager resultsMgr,
			CyServiceRegistrar registrar) {
		this.view = view;
		this.result = result;
		this.resultsMgr = resultsMgr;
		this.registrar = registrar;
	}

	@ProvidesTitle
	public String getTitle() {
		return ClusterLayoutAlgorithm.DISPLAY_NAME;
	}

	@Override
	public void run(TaskMonitor tm) throws Exception {
		UndoSupport undo = registrar.getService(UndoSupport.class);
		insertTasksAfterCurrentTask(new PrepareClusterLayoutTask(ClusterLayoutAlgorithm.DISPLAY_NAME, view,
				CyLayoutAlgorithm.ALL_NODE_VIEWS, null, context, resultsMgr, null, registrar, undo, result));
	}
}
