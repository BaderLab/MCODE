package ca.utoronto.tdccbr.mcode.internal.layout;

import java.util.Set;

import org.cytoscape.model.CyNode;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.view.layout.AbstractLayoutAlgorithm;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.View;
import org.cytoscape.work.TaskIterator;
import org.cytoscape.work.undo.UndoSupport;

import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEAnalyzeCommandTaskFactory;

/**
 * The MCODE Cluster Layout as a Cytoscape layout algorithm: clusters as compact disks, members on
 * concentric rings by score, unclustered nodes as satellites, optional edge bundling afterwards.
 * <p>
 * The optional layout attribute names a node column whose values are used as cluster ids instead of
 * an MCODE result.
 */
public class ClusterLayoutAlgorithm extends AbstractLayoutAlgorithm {

	public static final String NAME = "mcode-cluster";
	public static final String DISPLAY_NAME = "MCODE Cluster Layout";

	private final MCODEResultsManager resultsMgr;
	private final MCODEAnalyzeCommandTaskFactory analyzeFactory;
	private final CyServiceRegistrar registrar;

	public ClusterLayoutAlgorithm(MCODEResultsManager resultsMgr, MCODEAnalyzeCommandTaskFactory analyzeFactory,
			CyServiceRegistrar registrar, UndoSupport undoSupport) {
		super(NAME, DISPLAY_NAME, undoSupport);
		this.resultsMgr = resultsMgr;
		this.analyzeFactory = analyzeFactory;
		this.registrar = registrar;
	}

	@Override
	public TaskIterator createTaskIterator(CyNetworkView view, Object context, Set<View<CyNode>> nodesToLayOut,
			String layoutAttribute) {
		ClusterLayoutContext ctx = context instanceof ClusterLayoutContext c ? c : new ClusterLayoutContext();
		return new TaskIterator(new PrepareClusterLayoutTask(DISPLAY_NAME, view, nodesToLayOut, layoutAttribute, ctx,
				resultsMgr, analyzeFactory, registrar, undoSupport));
	}

	@Override
	public Object createLayoutContext() {
		return new ClusterLayoutContext();
	}

	@Override
	public Set<Class<?>> getSupportedNodeAttributeTypes() {
		return Set.of(Integer.class, Long.class, String.class);
	}

	@Override
	public boolean getSupportsSelectedOnly() {
		return true;
	}
}
