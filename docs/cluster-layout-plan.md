# MCODE Cluster Layout + Edge Bundling: Development Plan

Status: draft, 2026-09-03
Target: MCODE app, Cytoscape API 3.10.0, Java 17, LGPL 2.1

## Goal

Make large, highly interconnected networks ("hairballs") readable inside Cytoscape by:

1. Placing nodes so that position carries meaning (MCODE clusters as compact, separated disks).
2. Bundling the inter-cluster edges with a force-directed edge bundling (FDEB) engine based on
   Holten & van Wijk 2009, made cluster-aware so it scales to tens of thousands of edges.

Two user-facing features ship from this work:

| Feature | Where | What it does |
|---|---|---|
| **Cluster Layout** | Layout menu, MCODE results panel, command `mcode layout` | Runs (or reuses) MCODE, lays out clusters as disks, places unclustered nodes as satellites, optionally bundles edges at the end |
| **Bundle Edges (FDEB)** | Layout menu, command `mcode bundle` | Standalone bundler for any laid-out network; uses cluster membership when available |

## Design decisions already made

- Virtual two-level layout computed in memory. No CyGroups are created. Real groups + core CoSE stays
  as a fallback experiment only if the in-app result is not good enough.
- Cluster source: a fresh MCODE result for the network (default parameters, fluff off) or, if none
  exists, a new MCODE run. A node column can also be used as the cluster source when it is cheap.
- Bundler is cluster-aware: intra-cluster edges are skipped, inter-cluster edges are bucketed by
  cluster pair, and geometric compatibility is only computed within and between nearby buckets.
- Bends are written the same way core does it: a discrete mapping from a `BEND_MAP_ID` edge column
  to `EDGE_BEND`, so Layout → Clear All Edge Bends keeps working and no per-edge bypasses are needed.
- The engine has no Cytoscape dependency so it can be unit tested and benchmarked on plain arrays.

## Phases

### Phase 0: project prep (done 2026-09-07)

- `pom.xml`: `cytoscape.api.version` and `cytoscape.impl.version` 3.10.0, Java 17
  (`java.version`, compiler `release`), app version 2.1.0.
- Added the `cytoscape_thirdparty` repository over https. The 3.10 parent poms declare it over
  http, which Maven 3.8+ blocks, so transitive test dependencies (parallelcolt, jfreechart, swingx,
  l2fprod) failed to resolve until the same repository id was declared with an https URL.
- maven-bundle-plugin 4.2.1 crashes on modern JDKs (ConcurrentModificationException in bnd);
  bumped to 5.1.9. It adds `Require-Capability: osgi.ee JavaSE 17`, which is why 5.1.6 broke on
  Cytoscape 3.9 / Java 11 before and is fine for 3.10 / Java 17.
- `mvn clean verify` is green: 33 sources compile, 4 tests pass, jar builds with `[3.10,4)` import
  ranges and gson inlined. Only deprecation warnings (`new Double(...)` in NewAnalysisPanel).
- `pom.xml` uses CRLF line endings while the Java sources use LF; preserve each when editing.
- Eclipse `.settings` still say compliance 11; run Maven → Update Project in Eclipse to regenerate.
- Packages created with `package-info.java`:
  - `ca.utoronto.tdccbr.mcode.internal.bundling` (pure Java FDEB engine)
  - `ca.utoronto.tdccbr.mcode.internal.layout` (cluster layout model and algorithm)
  - tasks go in the existing `task` package

### Phase 1: feasibility spike (done 2026-09-07)

Code: `src/test/java/org/cytoscape/mcode/internal/spike/` (HairballGenerator, FdebSpike with a
`main`, MCODESpikeTest guarded by `-Dmcode.spike=true`). Machine: 10 cores, JDK 25, 12 GB heap.

**FDEB on inter-cluster edges, threshold 0.6, planted cluster membership, cluster-disk layout**

| Inter-cluster edges | All-pairs: compat / pairs / sim | Bucketed by cluster pair: compat / pairs / sim |
|---|---|---|
| 6,000 | 0.3 s / 0.8 M (4.6%) / 0.7 s | 0.06 s / 47 k (0.26%) / 0.05 s |
| 10,000 | 0.6 s / 2.7 M (5.4%) / 2.0 s | 0.05 s / 89 k (0.18%) / 0.08 s |
| 20,000 | 2.5 s / 10.7 M (5.4%) / 8.5 s | 0.08 s / 364 k (0.18%) / 0.3 s |
| 50,000 | 16 s / 67 M (5.4%, 638 MB) / 67 s | 0.04 s / 221 k (0.02%, 17 MB) / 0.3 s |

- Pair density on a cluster layout is a stable 5.4% for all-pairs; on a random hairball layout it is
  1.5%. Threshold 0.3 triples density (17%) and time.
- Bucketing by cluster pair gives a 30x reduction in pairs and 25x to 240x in time. All-pairs is
  still usable up to about 20k edges (11 s), so the standalone bundler without clusters is fine
  for mid-sized networks and bucketing is what makes 50k-plus edges cheap.

**MCODE defaults (fluff off) on synthetic hairballs**

| Nodes / edges | Score + find | Clusters | Coverage | Largest cluster |
|---|---|---|---|---|
| 1k / 10k | 0.3 s | 7 | 59% | 182 |
| 5k / 46k | 1.6 s | 34 | 53% | 696 |
| 10k / 144k | 7.4 s | 28 | 71% | 2,027 |

- MCODE is fast enough to run inside the layout task.
- It merges planted clusters into a few large ones on these dense synthetic graphs (one cluster
  held 20% of all nodes). The layout must cope with one or two giant disks; concentric rings by
  node score still work, but the satellite ring around a giant disk gets long.
- Bundling with MCODE's real clusters (fewer, larger buckets): see the row below.

**FDEB with the clusters MCODE actually found (threshold 0.6, bucketed by cluster pair)**

With MCODE's few large clusters, most edges end up inter-cluster (84% on the largest graph) and the
buckets are big, so bucketing alone is not enough at the top end. Capping the number of partners per
edge to the most compatible ones fixes it:

| Nodes / edges | Inter-cluster edges | Bucketed, no cap: compat / pairs / mem / sim | Cap 100: compat / pairs / mem / sim |
|---|---|---|---|
| 1k / 10k | 8,216 | 0.1 s / 0.5 M / 42 MB / 0.4 s | 0.1 s / 0.3 M / 17 MB / 0.2 s |
| 5k / 46k | 39,088 | 0.6 s / 8.4 M / 134 MB / 7.3 s | 0.8 s / 1.6 M / 32 MB / 1.2 s |
| 10k / 144k | 121,013 | 4.0 s / 99.6 M / 1134 MB / 112 s | 5.4 s / 5.6 M / 57 MB / 6.8 s |

Cap 300 on the largest graph: 7.5 s / 15.3 M / 361 MB / 14.8 s. Decision: partner cap is a
required engine feature (default 100, tunable), not an optional one. With cap 100 the whole
pipeline for the 10k / 144k graph is about 20 s (MCODE 7 s, compatibility 5 s, simulation 7 s).

**Rendering check in Cytoscape 3.10.4**

- Code (tag 3.10.4, `RenderDetailFlags.lodToBits` and `DingGraphLOD`): edge anchors are drawn only
  when the *visible* nodes plus edges are under `render.coarseDetailThreshold` (8000) AND the visible
  edges are under `render.edgeArrowThreshold` (1200). Counts are for the viewport, so bends appear
  when the user zooms in.
- "View → Always Show Graphics Details" is per view: it toggles the locked value of the Ding visual
  property `NETWORK_FORCE_HIGH_DETAIL` on the network view. An app can set the same locked value
  through the view's lexicon, so the bundler can force high detail on just the bundled view.
  Decision for Phase 3: tunable "Show graphics details on this view" (default on), no global
  property changes.
- Verified on screen: "LOD test A" (300 nodes, 2000 edges, core Bundle Edges applied) renders straight
  lines at fit-to-window; after setting the `NETWORK_FORCE_HIGH_DETAIL` bypass on its view through
  cyREST the same view shows the curved bundles, and removing the bypass hides them again. Both test
  networks were left in the running session (collection "LOD bend test") and can be deleted.
- The 2.1.0 jar was hot-loaded by the running 3.10.4 (App Manager reports version 2.1.0), so the
  bumped bundle resolves and starts.

Exit criteria met: cluster bucketing alone reaches the target sizes; no density-based engine needed
for the first release.

### Phase 2: FDEB engine (done 2026-09-07)

Package `ca.utoronto.tdccbr.mcode.internal.bundling`, no Cytoscape dependency:

- `ForceDirectedEdgeBundler` (engine), `BundlingParameters` (record + builder, validated),
  `BundlingResult` (polylines in input coordinates, stats, `resampled(e, handles)`),
  `BundlingProgress` (cancellation + progress hook), `EdgeCompatibility` (the four measures, with
  early-exit `total`), `Polyline` (arc-length resampling, Gaussian smoothing), and package-private
  `CompatibilityLists` (bucketed, capped, antiparallel partners encoded as `~j`).
- Tests: 31 in `org.cytoscape.mcode.internal.bundling` (measures against hand-computed values,
  resampling, smoothing, convergence of parallel and antiparallel pairs, perpendicular edges untouched,
  buckets, partner cap, zero-length edges, determinism, stability on a random hairball and on very
  short edges, cancellation, parameter validation, schedule counts).

Departures from the paper, all deliberate:

1. **Normalized attraction.** Each subdivision point moves `stepSize` of the way toward the
   compatibility-weighted, distance-weighted centroid of its partners' corresponding points, instead
   of summing absolute forces. The step is therefore independent of coordinate scale and partner
   count, and the paper's schedule (S0 = 0.04, halving per cycle) is stable without per-network
   tuning. d3.ForceBundle and jflowmap both need the user to retune S per graph for this reason.
2. **Spring clamp.** kP = K / (|P| * segments) explodes for very short edges once coordinates are
   normalized; the spring step is clamped so a point never overshoots the midpoint of its neighbours.
   Found by the engine benchmark (polylines blew up), now covered by a test.
3. **Softening** (new parameter, default 0.05 of the extent) in the distance weights, so partners that
   already coincide do not dominate the pull. Small effect in measurements, kept for robustness.
4. **Partner cap** (default 100) and **buckets**, as decided in Phase 1.

Not implemented (not needed so far): cross-bucket interaction for neighbouring buckets, per-edge
weights.

Measured with the production engine (10 cores):

| Case | Time | Compatible pairs |
|---|---|---|
| 20k inter-cluster edges, bucketed, cap 100 | 0.4 s | 182 k |
| 20k inter-cluster edges, all-pairs, cap 100 | 2.8 s | 879 k |
| 50k inter-cluster edges, bucketed, cap 100 | 0.3 s | 173 k |

Visual check (`spike/BundleShapeSpike`, `spike/RenderSpike` write PNGs): three cluster disks with
300 random edges between them bundle into one rope per disk pair with the defaults. A uniformly random
hairball bundles only weakly (mean lateral deviation 2 to 4% of edge length) because few of its edge
pairs are compatible at all; that is expected and is exactly why the cluster layout comes first.

### Phase 3: Bundle Edges task (done 2026-09-07)

- `task/BundleEdgesTask` (+ `BundleEdgesTaskFactory`, `BundleEdgesEdit`) and
  `layout/NodeClusterMap` (node to cluster assignment built from an `MCODEResult`; provides
  intra-cluster test and per-edge bucket id, reused by Phase 4).
- Registered twice from the same factory: as a `NetworkViewTaskFactory` under
  **Layout → MCODE → Bundle Edges** and as command **`mcode bundle`** (JSON result with bundled and
  straight edge counts, compatible pairs, whether clusters were used, and time).
- Tunables: scope (all edges, selected edges, edges between selected nodes), use MCODE clusters,
  compatibility threshold, stiffness, step size, cycles, iterations, max partners, smoothing,
  handles per edge (default 10), show graphics details for this view.
- **Bends are written as per-edge bypasses**, not through the `BEND_MAP_ID` discrete mapping the
  plan originally called for. Core's Clear All Edge Bends clears bypasses, the mapping and the style
  default alike, so both are compatible with it; bypasses need no hidden column, do not touch the
  user's style, and make undo a simple restore of the previous per-edge values.
- Clusters: the latest non-stale MCODE result for the network is used when "use MCODE clusters" is
  on (or an explicit `NodeClusterMap` is passed, which Phase 4 will do). Intra-cluster edges get
  their bend bypass cleared; the rest are bundled with cluster-pair buckets.
- Graphics detail: when the view exceeds `render.coarseDetailThreshold` or `render.edgeArrowThreshold`
  (read from cytoscape3.props, defaults 8000 and 1200), the Ding property `NETWORK_FORCE_HIGH_DETAIL`
  is set as a view bypass, exactly what View → Always Show Graphics Details does. Undo restores it.
- Undo/redo through `UndoSupport` with an `AbstractCyEdit` holding the previous and new bypasses.
- Build fix: the record type made bnd import `java.lang.runtime`, which Cytoscape 3.10's OSGi runtime
  does not export, so the bundle failed to resolve after hot-install. `<_noimportjava>true</_noimportjava>`
  in the maven-bundle-plugin instructions restores the pre-bnd-5 behaviour of importing no `java.*`
  packages (the 2.0.3 manifest had none either).
- Verified in the running 3.10.4: `mcode bundle` on a 300-node / 2000-edge view bundled all edges in
  268 ms and switched the view to high detail; after `mcode cluster` on a 1000-edge view, bundling
  used the two clusters, left 151 intra-cluster edges straight and bundled 849 in 66 ms.
- Tests: `NodeClusterMapTest` (lookup, intra-cluster, buckets) and `BundleEdgesEditTest`
  (undo/redo restore and reapply bypasses and the high-detail lock).

### Phase 4: Cluster Layout (done 2026-09-07)

Package `ca.utoronto.tdccbr.mcode.internal.layout`:

- `ClusterLayoutModel`: pure-Java two-level layout on arrays (members on concentric rings by score,
  satellites on rings around their most-connected cluster ordered by the direction of their other
  connections, cluster disks placed by a deterministic force-directed pass with collision
  avoidance and gravity, orphans on an outer circle, isolated nodes in a grid). 8 unit tests.
- `ClusterLayoutAlgorithm` (`AbstractLayoutAlgorithm`, name `mcode-cluster`, display name
  "MCODE Cluster Layout", supports selected-only and a node attribute of type Integer/Long/String
  as cluster source), `ClusterLayoutContext` (tunables: run MCODE if needed, satellites, node
  spacing, cluster spacing, bundle edges after layout, default off), `PrepareClusterLayoutTask`
  (resolves the cluster source and queues MCODE &rarr; layout &rarr; bundling), `ClusterLayoutTask`
  (`AbstractLayoutTask`, so undo, recentering and fit come from the framework), and
  `ClusterLayoutTaskFactory` (Layout &rarr; MCODE &rarr; Cluster Layout menu item with the options
  dialog, and command `mcode layout` with `network`, `clusterColumn` and the context tunables).
- Cluster sources, in order: a node column (layout attribute / `clusterColumn`), the latest
  non-stale MCODE result, or a new MCODE run with default parameters and fluff off. The MCODE run
  reuses `MCODEAnalyzeCommandTask` (its tunables are command-only, so no second dialog appears)
  and the result shows up in the MCODE panel as usual; `MCODEAnalyzeCommandTaskFactory.createTask()`
  was added so the parameters can be preset.
- Registration: the algorithm is registered as a `CyLayoutAlgorithm` (so it also appears directly in
  the Layout menu, in Layout Settings, and as the automatic `layout mcode-cluster` command) in
  addition to the Layout &rarr; MCODE submenu entry. Cytoscape's layout menu does not support
  submenus for layout algorithms, so grouping strictly under MCODE would mean dropping the
  `CyLayoutAlgorithm` registration; both are kept for now (one line to remove).
- Ordering score inside a cluster: the `MCODE::Score (n)` node column when the clusters come from
  MCODE, node degree otherwise.
- Verified in 3.10.4 on a synthetic 1000-node / 10k-edge hairball created through cyREST:
  `mcode layout bundleEdges=true` with no prior result ran MCODE (8 clusters), laid out and bundled
  in 1.6 s total; a second `mcode bundle` used the clusters (8016 bundled, 1999 straight, 0.4 s);
  `mcode layout clusterColumn="MCODE::Clusters (1)"` ran from the column source.
- Observation for Phase 5: with opaque edges the bundles between big disks read as a gray wall;
  with edge transparency around 25/255 the ropes are clearly visible. The MCODE style (or a
  dedicated "bundled" style) should set edge transparency.

**Fix 2026-09-08 (reported on the HIV-human PPI network, layout attribute "name").** With a column
whose values are all distinct, every node becomes its own cluster. The cluster-placement pass then
diverged: a hub was pulled once per incident edge, so the summed displacement exceeded the distance
and grew exponentially, leaving coordinates around 1e92 (the view looked empty). Fixes:
- pulls are averaged per cluster (divided by its number of super-edges) and each disk's step per
  iteration is capped to its own diameter plus gap; iterations scale down for very many clusters
  (O(c^2) per iteration); regression test with 500 singleton clusters and hubs;
- the task no longer lets `AbstractLayoutTask` recenter onto the previous centroid unconditionally.
  Cytoscape layouts all preserve the old centroid, so a view corrupted once stayed corrupted through
  every later layout (Grid included) and all spread was lost to floating-point rounding at 1e76.
  The task now recenters only onto a centroid whose magnitude is below 1e7, otherwise at the origin.
  Verified by pushing all nodes of the HIV network to 1e80 and running the layout: coordinates come
  back to about -2000..2000.
- Observation on that network (471 nodes, 917 edges, 12 small MCODE clusters): most nodes end up as
  satellites or on the outer orphan circle, which dominates the picture. Worth tuning in Phase 6
  (e.g. orphans as a second-level satellite ring, or a compact grid instead of one big circle).

### Phase 5: UI, docs, release (done 2026-09-08)

- Menus, as decided after trying them: the Layout menu carries only the regular layout algorithm
  ("MCODE Cluster Layout", with the usual Settings... panel); the two dialog-based entries were
  removed. Both actions live in the MCODE results panel's "Options..." menu instead, right after
  "View Source Network": **Apply Cluster Layout** (uses the selected result's clusters, default
  options) and **Bundle Edges** (default parameters, the selected result's clusters). Both act on the
  current view of the result's source network, or its first view.
- `PrepareClusterLayoutTask` gained an explicit-result constructor for that path, so the panel lays
  out with the result the user is looking at rather than the newest one.
- Commands `mcode layout` and `mcode bundle` keep all parameters; `layout mcode-cluster` is the
  framework-generated command of the layout algorithm.
- User documentation: `docs/cluster-layout-and-bundling.md` (features, options, commands, tips),
  also the source for the App Store text.
- Version is 2.1.0 (pom). The MCODE visual style was left unchanged; the edge-transparency tip is in
  the documentation instead of altering the existing style's look.

### Phase 6: validation (2026-09-08)

- Panel items now open their parameter dialogs: `ClusterLayoutOptionsTask` (carries the
  `ClusterLayoutContext` tunables and queues the layout for the selected result) and `BundleEdgesTask`
  itself are executed through the `DialogTaskManager`, which builds the dialog from the Tunables.
  The Layout menu entry stays dialog-free like the other layouts. "Use MCODE clusters" in the bundling
  dialog now also governs explicitly supplied clusters.
- MCODE style: default edge transparency 80/255 (`MCODEUtil.MCODE_STYLE_EDGE_TRANSPARENCY`), so
  bundles read as density when the MCODE style is applied; the network's own style is untouched.
- **Ivacaftor co-author network (6368 nodes, 10387 edges).** MCODE defaults: 1.0 s, 16 clusters
  covering 109 nodes (2%). Layout 1.0 s, bundling 0.8 s (10235 bundled, 152 straight, 150k pairs).
  With the Phase 4 model the result was one giant circle of 6000 orphans, useless. Model change:
  unclustered nodes attach to the nearest cluster by graph distance (level-synchronous multi-source
  BFS, ties by connection count) and fill the satellite rings in hop order; nodes that reach no
  cluster form one disk per connected component; the outer circle is gone. The network now shows 16
  "onion" disks plus small component disks, with visible bundles between them. Tests updated
  (component disks, hop order) and green: 51.
- Earlier validation this phase: HIV-human PPI (471 nodes, 12 small clusters) after the divergence
  fix, and the synthetic 1000 / 10k hairball (Phase 4).
- Open follow-ups: cross-bucket bundling for neighbouring buckets is still not needed; a "hop
  distance" node column could be written for styling the onion rings; the layout attribute path
  could accept list columns (MCODE's own cluster column is a list) more gracefully.
