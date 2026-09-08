# MCODE Cluster Layout and Edge Bundling (MCODE 2.1)

MCODE 2.1 adds two features for large, highly connected networks ("hairballs"): a layout that
arranges the network by its MCODE clusters, and force-directed edge bundling that turns the edges
between clusters into readable ropes.

## MCODE Cluster Layout

**Where:** Layout → MCODE Cluster Layout (all nodes, or selected nodes only); the "Options..." menu
of the MCODE results panel (Apply Cluster Layout); command `layout mcode-cluster` or `mcode layout`.

**What it does**

1. Finds the clusters. In order of preference: the node column chosen as the layout attribute
   (any Integer, Long or String column; equal values form a cluster, empty values mean "no
   cluster"), the latest MCODE result of the network, or a new MCODE analysis with default
   parameters and fluff off, which also appears in the MCODE panel.
2. Places each cluster as a compact disk. Members sit on concentric rings ordered by MCODE node
   score (best in the center), or by degree when the clusters come from a column.
3. Attaches every unclustered node to the nearest cluster by graph distance (direct neighbours
   first, then their neighbours, and so on; ties go to the cluster with most connections). They sit
   on rings around that disk, inner rings first, facing the other clusters they connect to. On
   sparse networks where MCODE covers few nodes, this turns each cluster into an "onion".
4. Nodes that reach no cluster form one disk per connected component; isolated nodes go in a grid.
5. Arranges all disks so connected ones are close and none overlap.

**Options** (Layout → Settings..., or the `mcode layout` command)

| Option | Default | Meaning |
|---|---|---|
| Run MCODE if the network has no result | on | Otherwise nodes without clusters are placed on a circle |
| Attach unclustered nodes to their most connected cluster | on | Off keeps them out of the cluster disks; they then form disks per connected component |
| Node spacing | 20 | Gap between neighbouring nodes |
| Cluster spacing | 100 | Gap between cluster disks |
| Bundle edges after layout | off | Runs Bundle Edges with default parameters afterwards |

Undo works as for any layout. The layout runs in a fraction of a second for thousands of nodes.

## Bundle Edges

**Where:** the "Options..." menu of the MCODE results panel (Bundle Edges, with the parameters
dialog, using the clusters of the selected result); command `mcode bundle`; Layout → MCODE Cluster Layout with
"Bundle edges after layout".

**What it does.** Force-directed edge bundling after Holten and van Wijk (2009): edges are
subdivided and compatible edges (similar angle, length, position and visibility) attract each
other over several refinement cycles, so edges that run together merge into bundles. When MCODE
clusters are known, edges inside a cluster stay straight and only edges that connect the same
pair of clusters attract each other, which makes bundling fast on tens of thousands of edges.

The result is written as edge bend bypasses, so Layout → Clear All Edge Bends removes it and
Edit → Undo reverts it. Cytoscape hides edge bends on large views unless View → Always Show
Graphics Details is on; Bundle Edges switches that on for the bundled view when needed.

**Tip:** bundles are much easier to see with translucent edges. The MCODE style (Options... →
Apply MCODE Style) uses edge transparency 80; for other styles set Edge Transparency to about 25
to 80.

**Parameters** (`mcode bundle`)

| Parameter | Default | Meaning |
|---|---|---|
| scope | All edges | Or selected edges only, or edges between selected nodes |
| useClusters | true | Use the latest MCODE result; intra-cluster edges stay straight |
| threshold | 0.6 | Minimum compatibility for two edges to attract (lower bundles more) |
| stiffness | 0.1 | Spring constant; higher keeps edges straighter |
| stepSize | 0.04 | Initial step, halved every cycle |
| cycles / iterations | 6 / 50 | Refinement schedule |
| maxPartners | 100 | Most compatible partners kept per edge |
| smoothing | 0 | Gaussian smoothing of the bundles, 0 to 1 |
| handles | 10 | Edge bend handles written per edge |
| forceHighDetail | true | Switch the view to Always Show Graphics Details when needed |

## Commands, in one script

```
network load file file="my-hairball.cx2"
mcode layout bundleEdges=true
```

or, keeping control of the bundling parameters:

```
mcode cluster fluff=false
mcode layout
mcode bundle threshold=0.5 handles=12
```

## Implementation notes

The bundling engine (`ca.utoronto.tdccbr.mcode.internal.bundling`) has no Cytoscape dependency.
It departs from the paper in three places, all for robustness on large networks: the attraction
between compatible edges is normalized so the step size is independent of coordinate scale and
partner count, the spring step is clamped for very short edges, and each edge keeps at most a
fixed number of partners. See `docs/cluster-layout-plan.md` for the measurements behind these
choices.
