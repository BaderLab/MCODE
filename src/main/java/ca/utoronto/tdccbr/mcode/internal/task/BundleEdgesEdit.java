package ca.utoronto.tdccbr.mcode.internal.task;

import static org.cytoscape.view.presentation.property.BasicVisualLexicon.EDGE_BEND;

import java.util.Map;

import org.cytoscape.model.CyEdge;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.View;
import org.cytoscape.view.model.VisualProperty;
import org.cytoscape.view.presentation.property.values.Bend;
import org.cytoscape.work.undo.AbstractCyEdit;

/**
 * Undo/redo of a Bundle Edges run: restores the edge bend bypasses (a null value means "no bypass")
 * and the view's forced-high-detail bypass.
 */
public class BundleEdgesEdit extends AbstractCyEdit {

	private final CyNetworkView view;
	private final Map<View<CyEdge>, Bend> before;
	private final Map<View<CyEdge>, Bend> after;
	private final VisualProperty<Boolean> highDetailVp;
	private final Boolean highDetailBefore;
	private final Boolean highDetailAfter;

	public BundleEdgesEdit(CyNetworkView view, Map<View<CyEdge>, Bend> before, Map<View<CyEdge>, Bend> after,
			VisualProperty<Boolean> highDetailVp, Boolean highDetailBefore, Boolean highDetailAfter) {
		super("Bundle Edges");
		this.view = view;
		this.before = before;
		this.after = after;
		this.highDetailVp = highDetailVp;
		this.highDetailBefore = highDetailBefore;
		this.highDetailAfter = highDetailAfter;
	}

	@Override
	public void undo() {
		apply(before, highDetailBefore);
	}

	@Override
	public void redo() {
		apply(after, highDetailAfter);
	}

	private void apply(Map<View<CyEdge>, Bend> bends, Boolean highDetail) {
		for (Map.Entry<View<CyEdge>, Bend> e : bends.entrySet()) {
			if (e.getValue() == null)
				e.getKey().clearValueLock(EDGE_BEND);
			else
				e.getKey().setLockedValue(EDGE_BEND, e.getValue());
		}
		if (highDetailVp != null) {
			if (highDetail == null)
				view.clearValueLock(highDetailVp);
			else
				view.setLockedValue(highDetailVp, highDetail);
		}
		view.updateView();
	}
}
