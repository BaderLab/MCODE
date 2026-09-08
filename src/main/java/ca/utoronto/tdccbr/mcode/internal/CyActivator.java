package ca.utoronto.tdccbr.mcode.internal;

import static org.cytoscape.work.ServiceProperties.COMMAND;
import static org.cytoscape.work.ServiceProperties.COMMAND_DESCRIPTION;
import static org.cytoscape.work.ServiceProperties.COMMAND_EXAMPLE_JSON;
import static org.cytoscape.work.ServiceProperties.COMMAND_LONG_DESCRIPTION;
import static org.cytoscape.work.ServiceProperties.COMMAND_NAMESPACE;
import static org.cytoscape.work.ServiceProperties.COMMAND_SUPPORTS_JSON;
import static org.cytoscape.work.ServiceProperties.INSERT_SEPARATOR_AFTER;
import static org.cytoscape.work.ServiceProperties.INSERT_SEPARATOR_BEFORE;
import static org.cytoscape.work.ServiceProperties.MENU_GRAVITY;
import static org.cytoscape.work.ServiceProperties.PREFERRED_MENU;
import static org.cytoscape.work.ServiceProperties.TITLE;

import java.util.Properties;

import org.cytoscape.application.CyApplicationManager;
import org.cytoscape.application.events.SetCurrentNetworkListener;
import org.cytoscape.application.swing.CyAction;
import org.cytoscape.application.swing.CyColumnPresentation;
import org.cytoscape.application.swing.CySwingApplication;
import org.cytoscape.application.swing.CytoPanelName;
import org.cytoscape.model.CyNetworkManager;
import org.cytoscape.model.events.AddedEdgesListener;
import org.cytoscape.model.events.AddedNodesListener;
import org.cytoscape.model.events.NetworkAboutToBeDestroyedListener;
import org.cytoscape.model.events.RemovedEdgesListener;
import org.cytoscape.model.events.RemovedNodesListener;
import org.cytoscape.model.subnetwork.CyRootNetworkManager;
import org.cytoscape.service.util.AbstractCyActivator;
import org.cytoscape.service.util.CyServiceRegistrar;
import org.cytoscape.util.swing.FileUtil;
import org.cytoscape.view.layout.CyLayoutAlgorithm;
import org.cytoscape.view.model.CyNetworkViewFactory;
import org.cytoscape.view.model.CyNetworkViewManager;
import org.cytoscape.view.vizmap.VisualMappingFunctionFactory;
import org.cytoscape.view.vizmap.VisualMappingManager;
import org.cytoscape.view.vizmap.VisualStyleFactory;
import org.cytoscape.work.TaskFactory;
import org.cytoscape.work.undo.UndoSupport;
import org.osgi.framework.BundleContext;

import ca.utoronto.tdccbr.mcode.internal.action.AnalysisAction;
import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutAlgorithm;
import ca.utoronto.tdccbr.mcode.internal.layout.ClusterLayoutTaskFactory;
import ca.utoronto.tdccbr.mcode.internal.model.MCODEResultsManager;
import ca.utoronto.tdccbr.mcode.internal.task.BundleEdgesTaskFactory;
import ca.utoronto.tdccbr.mcode.internal.task.CreateClusterNetworkViewTaskFactory;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEAnalyzeCommandTaskFactory;
import ca.utoronto.tdccbr.mcode.internal.task.MCODEOpenTaskFactory;
import ca.utoronto.tdccbr.mcode.internal.util.MCODEUtil;
import ca.utoronto.tdccbr.mcode.internal.view.MCODEColumnPresentation;
import ca.utoronto.tdccbr.mcode.internal.view.MCODEMainPanel;
import ca.utoronto.tdccbr.mcode.internal.view.MainPanelMediator;

/**
 * * Copyright (c) 2004 Memorial Sloan-Kettering Cancer Center
 * *
 * * Code written by: Gary Bader
 * * Authors: Gary Bader, Ethan Cerami, Chris Sander
 * *
 * * This library is free software; you can redistribute it and/or modify it
 * * under the terms of the GNU Lesser General Public License as published
 * * by the Free Software Foundation; either version 2.1 of the License, or
 * * any later version.
 * *
 * * This library is distributed in the hope that it will be useful, but
 * * WITHOUT ANY WARRANTY, WITHOUT EVEN THE IMPLIED WARRANTY OF
 * * MERCHANTABILITY OR FITNESS FOR A PARTICULAR PURPOSE.  The software and
 * * documentation provided hereunder is on an "as is" basis, and
 * * Memorial Sloan-Kettering Cancer Center
 * * has no obligations to provide maintenance, support,
 * * updates, enhancements or modifications.  In no event shall the
 * * Memorial Sloan-Kettering Cancer Center
 * * be liable to any party for direct, indirect, special,
 * * incidental or consequential damages, including lost profits, arising
 * * out of the use of this software and its documentation, even if
 * * Memorial Sloan-Kettering Cancer Center
 * * has been advised of the possibility of such damage.  See
 * * the GNU Lesser General Public License for more details.
 * *
 * * You should have received a copy of the GNU Lesser General Public License
 * * along with this library; if not, write to the Free Software Foundation,
 * * Inc., 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA.
 * *
 * * User: Gary Bader
 * * Date: Jun 25, 2004
 * * Time: 7:00:13 PM
 * * Description: Utilities for MCODE
 */

public class CyActivator extends AbstractCyActivator {

	private CyServiceRegistrar registrar;
	private MCODEUtil mcodeUtil;
	private MainPanelMediator mainPanelMediator;
	
	@Override
	public void start(BundleContext bc) {
		registrar = getService(bc, CyServiceRegistrar.class);
		
		var appMgr = getService(bc, CyApplicationManager.class);
		var netViewMgr = getService(bc, CyNetworkViewManager.class);
		var netMgr = getService(bc, CyNetworkManager.class);
		
		var netViewFactory = getService(bc, CyNetworkViewFactory.class);
		var rootNetworkMgr = getService(bc, CyRootNetworkManager.class);
		
		var swingApp = getService(bc, CySwingApplication.class);
		
		var visualStyleFactory = getService(bc, VisualStyleFactory.class);
		var visualMappingMgr = getService(bc, VisualMappingManager.class);
		var discreteMappingFactory = getService(bc, VisualMappingFunctionFactory.class, "(mapping.type=discrete)");
		var continuousMappingFactory = getService(bc, VisualMappingFunctionFactory.class, "(mapping.type=continuous)");
		
		var fileUtil = getService(bc, FileUtil.class);
		
		mcodeUtil = new MCODEUtil(netViewFactory, rootNetworkMgr,
								  appMgr, netMgr, netViewMgr, visualStyleFactory,
								  visualMappingMgr, swingApp, discreteMappingFactory,
								  continuousMappingFactory, fileUtil);
		
		var resultsMgr = new MCODEResultsManager(mcodeUtil);
		registerService(bc, resultsMgr, AddedNodesListener.class);
		registerService(bc, resultsMgr, AddedEdgesListener.class);
		registerService(bc, resultsMgr, RemovedNodesListener.class);
		registerService(bc, resultsMgr, RemovedEdgesListener.class);

		closeMCODEPanels();
		
		var analysisAction = new AnalysisAction("Analyze Current Network", resultsMgr, mcodeUtil, registrar);
		registerService(bc, analysisAction, CyAction.class);
		registerService(bc, analysisAction, SetCurrentNetworkListener.class);
		registerService(bc, analysisAction, AddedNodesListener.class);
		registerService(bc, analysisAction, AddedEdgesListener.class);
		registerService(bc, analysisAction, RemovedNodesListener.class);
		registerService(bc, analysisAction, RemovedEdgesListener.class);
		
		// View Mediators
		mainPanelMediator = new MainPanelMediator(analysisAction, resultsMgr, mcodeUtil, registrar);
		registerService(bc, mainPanelMediator, NetworkAboutToBeDestroyedListener.class);
		registerService(bc, mainPanelMediator, SetCurrentNetworkListener.class);
		
		// Tasks
		{
			var factory = new MCODEOpenTaskFactory(mainPanelMediator);
			var props = new Properties();
			props.setProperty(PREFERRED_MENU, "Apps");
			props.setProperty(TITLE, "MCODE");
			
			registerService(bc, factory, TaskFactory.class, props);
		}
		
		// Commands
		var analyzeCommandFactory = new MCODEAnalyzeCommandTaskFactory(analysisAction, resultsMgr, mainPanelMediator, mcodeUtil, registrar);
		{
			var factory = analyzeCommandFactory;
			var props = new Properties();
			props.setProperty(COMMAND, "cluster");
			props.setProperty(COMMAND_NAMESPACE, "mcode");
			props.setProperty(COMMAND_DESCRIPTION, "Finds clusters in a network.");
			props.setProperty(COMMAND_LONG_DESCRIPTION, "Analyzes the specified network in order to find clusters.");
			props.setProperty(COMMAND_SUPPORTS_JSON, "true");
			props.setProperty(COMMAND_EXAMPLE_JSON,
					"{ \"id\": 1, "
					+ "\"clusters\": [ "
					+ "{ \"rank\": 1, \"name\": \"Cluster 1\", \"score\": 3.335, \"seedNode\": 178, \"nodes\": [ 184, 177, 178, 175 ] }, "
					+ "{ \"rank\": 2, \"name\": \"Cluster 2\", \"score\": 2.41, \"seedNode\": 185, \"nodes\": [ 192, 201, 185, 189, 270 ] } "
					+ "] "
					+ "}"
			);
			
			registerService(bc, factory, TaskFactory.class, props);
		}
		{
			var factory = new CreateClusterNetworkViewTaskFactory(resultsMgr, mcodeUtil, registrar);
			var props = new Properties();
			props.setProperty(COMMAND, "view");
			props.setProperty(COMMAND_NAMESPACE, "mcode");
			props.setProperty(COMMAND_DESCRIPTION, "Creates a view from a cluster.");
			props.setProperty(COMMAND_LONG_DESCRIPTION, "Creates a network and view from the specified MCODE cluster and returns the new view's SUID.");
			props.setProperty(COMMAND_SUPPORTS_JSON, "true");
			props.setProperty(COMMAND_EXAMPLE_JSON, "{ \"view\": 104 }");
			
			registerService(bc, factory, TaskFactory.class, props);
		}
		
		// Column namespace
		{
			var undoSupport = getService(bc, UndoSupport.class);
			var layout = new ClusterLayoutAlgorithm(resultsMgr, analyzeCommandFactory, registrar, undoSupport);
			// As a regular layout algorithm: Layout menu, Layout Settings dialog, "layout mcode-cluster" command
			var layoutProps = new Properties();
			layoutProps.setProperty("preferredTaskManager", "menu");
			layoutProps.setProperty(TITLE, layout.toString());
			layoutProps.setProperty(MENU_GRAVITY, "80.000");
			layoutProps.setProperty(INSERT_SEPARATOR_BEFORE, "true");
			layoutProps.setProperty(INSERT_SEPARATOR_AFTER, "true");
			registerService(bc, layout, CyLayoutAlgorithm.class, layoutProps);

			var factory = new ClusterLayoutTaskFactory(layout, registrar);
			// Layout > MCODE submenu entry (options dialog, all nodes)
//			var menuProps = new Properties();
//			menuProps.setProperty(PREFERRED_MENU, "Layout");
//			menuProps.setProperty(TITLE, layout.toString() + " (Advanced)...");
//			menuProps.setProperty(ENABLE_FOR, "networkAndView");
//			menuProps.setProperty(IN_MENU_BAR, "true");
//			menuProps.setProperty(MENU_GRAVITY, "80.001");
//			menuProps.setProperty(TOOLTIP, "Lays out MCODE clusters as compact disks, with unclustered nodes around them.");
//			registerService(bc, factory, NetworkViewTaskFactory.class, menuProps);
			// Command
			var cmdProps = new Properties();
			cmdProps.setProperty(COMMAND, "layout");
			cmdProps.setProperty(COMMAND_NAMESPACE, "mcode");
			cmdProps.setProperty(COMMAND_DESCRIPTION, "Lays out a network by its MCODE clusters.");
			cmdProps.setProperty(COMMAND_LONG_DESCRIPTION,
					"Two-level layout: MCODE clusters (or the values of a node column) become compact disks, "
					+ "members are placed on concentric rings by score, unclustered nodes are attached to the "
					+ "cluster they connect to most, and edges can optionally be bundled afterwards. Runs MCODE "
					+ "first when the network has no result.");
			cmdProps.setProperty(COMMAND_SUPPORTS_JSON, "false");
			registerService(bc, factory, TaskFactory.class, cmdProps);
		}
		{
			var factory = new BundleEdgesTaskFactory(resultsMgr, registrar);
			// Layout menu (needs a network view)
//			var menuProps = new Properties();
//			menuProps.setProperty(PREFERRED_MENU, "Layout");
//			menuProps.setProperty(TITLE, "Force-Directed Edge Bundling (by MCODE)...");
//			menuProps.setProperty(ENABLE_FOR, "networkAndView");
//			menuProps.setProperty(IN_MENU_BAR, "true");
//			menuProps.setProperty(MENU_GRAVITY, "80.002");
//			menuProps.setProperty(INSERT_SEPARATOR_AFTER, "true");
//			menuProps.setProperty(TOOLTIP, "Uses MCODE clusters when available.");
//			registerService(bc, factory, NetworkViewTaskFactory.class, menuProps);
			// Command
			var cmdProps = new Properties();
			cmdProps.setProperty(COMMAND, "bundle");
			cmdProps.setProperty(COMMAND_NAMESPACE, "mcode");
			cmdProps.setProperty(COMMAND_DESCRIPTION, "Bundles the edges of a network view.");
			cmdProps.setProperty(COMMAND_LONG_DESCRIPTION,
					"Applies force-directed edge bundling (Holten & van Wijk, 2009) to the view of the specified "
					+ "network and writes the result as edge bend bypasses. If an MCODE result exists for the network, "
					+ "intra-cluster edges are left straight and only edges connecting the same pair of clusters are "
					+ "bundled together.");
			cmdProps.setProperty(COMMAND_SUPPORTS_JSON, "true");
			cmdProps.setProperty(COMMAND_EXAMPLE_JSON,
					"{ \"bundledEdges\": 1820, \"straightEdges\": 450, \"compatiblePairs\": 15176, "
					+ "\"usedClusters\": true, \"millis\": 812 }");
			registerService(bc, factory, TaskFactory.class, cmdProps);
		}
		{
			var props = new Properties();
			props.put(CyColumnPresentation.NAMESPACE, MCODEUtil.NAMESPACE);
			registerService(bc, new MCODEColumnPresentation(), CyColumnPresentation.class, props);
		}
	}
	
	@Override
	public void shutDown() {
		mainPanelMediator.disposeNewAnalysisDialog();
		closeMCODEPanels();
		super.shutDown();
	}
	
	private void closeMCODEPanels() {
		// First, unregister result panels from old versions of MCODE
		var resPanel = registrar.getService(CySwingApplication.class).getCytoPanel(CytoPanelName.EAST);
		
		if (resPanel != null) {
			int count = resPanel.getCytoPanelComponentCount();
			
			try {
				for (int i = 0; i < count; i++) {
					var comp = resPanel.getComponentAt(i);
					
					// Compare the class names to also get panels that may have been left by old versions of MCODE
					if (comp.getClass().getName().equals("ca.utoronto.tdccbr.mcode.internal.view.MCODEResultsPanel"))
						registrar.unregisterAllServices(comp);
				}
			} catch (Exception e) {
			}
		}
		
		// Then unregister the main panel...
		var ctrlPanel = registrar.getService(CySwingApplication.class).getCytoPanel(CytoPanelName.WEST);
		
		if (ctrlPanel != null) {
			int count = ctrlPanel.getCytoPanelComponentCount();
	
			for (int i = 0; i < count; i++) {
				try {
					var comp = ctrlPanel.getComponentAt(i);
					var name = comp.getClass().getName();
					
					// Compare the class names to also get panels that may have been left by old versions of MCODE
					if (name.equals(MCODEMainPanel.class.getName()))
						registrar.unregisterAllServices(comp);
				} catch (Exception e) {
				}
			}
		}
	}
}
