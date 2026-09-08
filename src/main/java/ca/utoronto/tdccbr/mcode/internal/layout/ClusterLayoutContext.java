package ca.utoronto.tdccbr.mcode.internal.layout;

import org.cytoscape.work.Tunable;

/**
 * User-facing options of the MCODE Cluster Layout (the layout "context" in Cytoscape's terms).
 */
public class ClusterLayoutContext {

	@Tunable(
			description = "Run MCODE if the network has no result:",
			longDescription = "When the network has no fresh MCODE result (and no cluster column is given), run MCODE "
					+ "with its default parameters and fluff off before laying out.",
			exampleStringValue = "true",
			groups = { "Clusters" },
			gravity = 1.0
	)
	public boolean runMCODE = true;

	@Tunable(
			description = "Attach unclustered nodes to their most connected cluster:",
			longDescription = "Place each unclustered node on a ring around the cluster it has most edges to. "
					+ "When false, unclustered nodes go on an outer circle.",
			exampleStringValue = "true",
			groups = { "Clusters" },
			gravity = 2.0
	)
	public boolean satellites = true;

	@Tunable(
			description = "Node spacing:",
			longDescription = "Gap between neighbouring nodes, in view units.",
			exampleStringValue = "20",
			groups = { "Spacing" },
			gravity = 10.0
	)
	public double nodeSpacing = 20;

	@Tunable(
			description = "Cluster spacing:",
			longDescription = "Gap between cluster disks, in view units.",
			exampleStringValue = "100",
			groups = { "Spacing" },
			gravity = 11.0
	)
	public double clusterSpacing = 100;

	@Tunable(
			description = "Bundle edges after layout:",
			longDescription = "Run Bundle Edges (with default parameters and the same clusters) once the nodes are placed.",
			exampleStringValue = "false",
			groups = { "Edges" },
			gravity = 20.0
	)
	public boolean bundleEdges = false;

	public ClusterLayoutModel.Options toOptions() {
		var o = new ClusterLayoutModel.Options();
		o.nodeSpacing = Math.max(0, nodeSpacing);
		o.clusterSpacing = Math.max(0, clusterSpacing);
		o.satellites = satellites;
		return o;
	}
}
