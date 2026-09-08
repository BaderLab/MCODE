package org.cytoscape.mcode.internal.task;

import static org.cytoscape.view.presentation.property.BasicVisualLexicon.EDGE_BEND;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.HashMap;
import java.util.Map;

import org.cytoscape.model.CyEdge;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.View;
import org.cytoscape.view.model.VisualProperty;
import org.cytoscape.view.presentation.property.values.Bend;
import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.task.BundleEdgesEdit;

public class BundleEdgesEditTest {

	@Test
	@SuppressWarnings("unchecked")
	public void undoRestoresPreviousBypassesAndRedoReappliesThem() {
		CyNetworkView view = mock(CyNetworkView.class);
		View<CyEdge> hadBend = mock(View.class);
		View<CyEdge> hadNoBend = mock(View.class);
		View<CyEdge> straightened = mock(View.class);
		Bend oldBend = mock(Bend.class), newBend1 = mock(Bend.class), newBend2 = mock(Bend.class), oldBend3 = mock(Bend.class);
		VisualProperty<Boolean> hd = mock(VisualProperty.class);

		Map<View<CyEdge>, Bend> before = new HashMap<>();
		before.put(hadBend, oldBend);
		before.put(hadNoBend, null);
		before.put(straightened, oldBend3);
		Map<View<CyEdge>, Bend> after = new HashMap<>();
		after.put(hadBend, newBend1);
		after.put(hadNoBend, newBend2);
		after.put(straightened, null);

		BundleEdgesEdit edit = new BundleEdgesEdit(view, before, after, hd, null, Boolean.TRUE);

		edit.undo();
		verify(hadBend).setLockedValue(EDGE_BEND, oldBend);
		verify(hadNoBend).clearValueLock(EDGE_BEND);
		verify(straightened).setLockedValue(EDGE_BEND, oldBend3);
		verify(view).clearValueLock(hd);
		verify(view, times(1)).updateView();

		edit.redo();
		verify(hadBend).setLockedValue(EDGE_BEND, newBend1);
		verify(hadNoBend).setLockedValue(EDGE_BEND, newBend2);
		verify(straightened).clearValueLock(EDGE_BEND);
		verify(view).setLockedValue(hd, Boolean.TRUE);
		verify(view, times(2)).updateView();
	}

	@Test
	@SuppressWarnings("unchecked")
	public void withoutHighDetailPropertyTheViewLockIsUntouched() {
		CyNetworkView view = mock(CyNetworkView.class);
		BundleEdgesEdit edit = new BundleEdgesEdit(view, new HashMap<>(), new HashMap<>(), null, null, null);
		edit.undo();
		edit.redo();
		verify(view, never()).clearValueLock(org.mockito.ArgumentMatchers.any(VisualProperty.class));
		verify(view, times(2)).updateView();
	}
}
