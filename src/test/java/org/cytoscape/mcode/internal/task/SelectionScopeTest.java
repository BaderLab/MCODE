package org.cytoscape.mcode.internal.task;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.HeadlessException;
import java.util.ArrayList;
import java.util.List;

import org.cytoscape.application.CyApplicationManager;
import org.cytoscape.application.swing.CySwingApplication;
import org.cytoscape.mcode.internal.AbstractMCODETest;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNetworkManager;
import org.cytoscape.model.CyNode;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.util.swing.FileUtil;
import org.cytoscape.view.model.CyNetworkViewManager;
import org.cytoscape.view.vizmap.VisualMappingFunctionFactory;
import org.cytoscape.view.vizmap.VisualMappingManager;
import org.cytoscape.view.vizmap.VisualStyleFactory;
import org.cytoscape.work.FinishStatus;
import org.cytoscape.work.ObservableTask;
import org.cytoscape.work.TaskIterator;
import org.cytoscape.work.TaskMonitor;
import org.cytoscape.work.TaskObserver;
import org.cytoscape.work.swing.DialogTaskManager;
import org.junit.Before;
import org.junit.Test;

import ca.utoronto.tdccbr.mcode.internal.action.AnalysisAction;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEAnalysisScope;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResult;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEAnalyzeCommandTask;
import ca.utoronto.tdccbr.mcode.internal.util.MCODEUtil;
import ca.utoronto.tdccbr.mcode.internal.view.MainPanelMediator;

/**
 * Finds clusters only around the selected nodes.
 */
public class SelectionScopeTest extends AbstractMCODETest {

	private CyServiceRegistrar registrar;
	private AnalysisAction action;
	private CyNetwork network;
	private CyNode node;

	@Before
	public void setUp() {
		System.setProperty("java.awt.headless", "true");
		
		// Two separate complete graphs, so there are two clusters
		network = createCompleteGraph(5);
		node = network.getNodeList().get(0);
		var nodes = new ArrayList<CyNode>();
		
		for (int i = 0; i < 6; i++) {
			var newNode = network.addNode();
			
			for (var n : nodes)
				network.addEdge(newNode, n, false);
			
			nodes.add(newNode);
		}
		
		var appMgr = mock(CyApplicationManager.class);
		when(appMgr.getCurrentNetwork()).thenReturn(network);
		var netMgr = mock(CyNetworkManager.class);
		when(netMgr.getNetwork(network.getSUID())).thenReturn(network);
		var netViewMgr = mock(CyNetworkViewManager.class);
		var swingApp = mock(CySwingApplication.class);
		var taskMgr = mock(DialogTaskManager.class);
		doAnswer(invocation -> {
			var results = runTasks((TaskIterator) invocation.getArguments()[0]);
			var observer = (TaskObserver) invocation.getArguments()[1];
			
			for (var task : results)
				observer.taskFinished(task);
			
			observer.allFinished(FinishStatus.getSucceeded());
			
			return null;
		}).when(taskMgr).execute(any(TaskIterator.class), any(TaskObserver.class));
		
		registrar = mock(CyServiceRegistrar.class);
		when(registrar.getService(CyApplicationManager.class)).thenReturn(appMgr);
		when(registrar.getService(CyNetworkManager.class)).thenReturn(netMgr);
		when(registrar.getService(CyNetworkViewManager.class)).thenReturn(netViewMgr);
		when(registrar.getService(CySwingApplication.class)).thenReturn(swingApp);
		when(registrar.getService(DialogTaskManager.class)).thenReturn(taskMgr);
		
		var vmfFactory = mock(VisualMappingFunctionFactory.class);
		mcodeUtil = new MCODEUtil(netViewTestSupport.getNetworkViewFactory(), netViewTestSupport.getRootNetworkFactory(),
				appMgr, netMgr, netViewMgr, mock(VisualStyleFactory.class), mock(VisualMappingManager.class), swingApp,
				vmfFactory, vmfFactory, mock(FileUtil.class));
		resultsMgr = new MCODEResultsManager(mcodeUtil);
		action = new AnalysisAction("Analyze Current Network", resultsMgr, mcodeUtil, registrar);
	}

	@Test
	public void testCommand() throws Exception {
		select(node);
		runCommand("SELECTION", 2);
		
		assertOnlySelectedCluster(1);
	}

	@Test
	public void testCommandUsesOtherParameters() throws Exception {
		select(node);
		runCommand("SELECTION", 5); // the selected cluster is only a 4-core
		
		assertEquals(0, resultsMgr.getResultsCount());
	}

	@Test
	public void testCommandAfterNetworkScope() throws Exception {
		runCommand("NETWORK", 2);
		assertEquals(2, resultsMgr.getResult(1).getClusters().size());
		
		select(node);
		runCommand("SELECTION", 2);
		
		assertOnlySelectedCluster(2);
	}

	@Test
	public void testCommandWithInvalidScope() throws Exception {
		try {
			runCommand("NODES", 2);
			fail("It should not accept the scope");
		} catch (IllegalArgumentException e) {
			assertEquals("Invalid scope 'NODES'. It must be SELECTION or NETWORK.", e.getMessage());
		}
	}

	@Test
	public void testAnalyzeAfterEmptySelection() {
		mcodeUtil.getParameterManager().getLiveParams().setScope(MCODEAnalysisScope.SELECTION);
		analyzeWithEmptySelection();
		
		select(node);
		action.actionPerformed(null);
		
		assertOnlySelectedCluster(1);
	}

	@Test
	public void testAnalyzeWithNewScoringParametersAfterEmptySelection() {
		var params = mcodeUtil.getParameterManager().getLiveParams();
		action.actionPerformed(null);
		assertEquals(2, resultsMgr.getResult(1).getClusters().size());
		
		params.setScope(MCODEAnalysisScope.SELECTION);
		params.setDegreeCutoff(5); // only the nodes of the bigger graph have that many neighbors
		analyzeWithEmptySelection();
		
		select(network.getNodeList().get(5));
		action.actionPerformed(null);
		
		assertOnlySelectedCluster(2);
		assertEquals(0.0, mcodeUtil.getNetworkAlgorithm(network.getSUID()).getNodeScore(node.getSUID(), 2), 0.0);
	}

	private void analyzeWithEmptySelection() {
		try {
			action.actionPerformed(null);
			fail("It should show a warning");
		} catch (HeadlessException e) {
			// The warning can't be shown here
		}
	}

	private void runCommand(String scope, int kCore) throws Exception {
		var task = new MCODEAnalyzeCommandTask(action, resultsMgr, mock(MainPanelMediator.class), mcodeUtil, registrar);
		task.setScope(scope);
		task.params.setKCore(kCore);
		runTasks(new TaskIterator(task));
	}

	private List<ObservableTask> runTasks(TaskIterator iterator) throws Exception {
		var list = new ArrayList<ObservableTask>();
		
		while (iterator.hasNext()) {
			var task = iterator.next();
			task.run(mock(TaskMonitor.class));
			
			if (task instanceof ObservableTask)
				list.add((ObservableTask) task);
		}
		
		return list;
	}

	private void select(CyNode node) {
		network.getRow(node).set(CyNetwork.SELECTED, true);
	}

	private void assertOnlySelectedCluster(int resultId) {
		MCODEResult result = resultsMgr.getResult(resultId);
		assertNotNull(result);
		assertEquals(1, result.getClusters().size());
		
		for (var n : network.getNodeList()) {
			if (network.getRow(n).get(CyNetwork.SELECTED, Boolean.class))
				assertTrue(result.getClusters().get(0).getNodes().contains(n.getSUID()));
		}
	}
}
