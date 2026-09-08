package ca.utoronto.tdccbr.mcode.internal.bundling;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/**
 * For every edge, the indices and compatibility scores of the edges it interacts with.
 * <p>
 * Partners are encoded as {@code j} when the two edges point the same way and {@code ~j} when they
 * are antiparallel, so the simulation can pair subdivision point k with point (P + 1 - k). At most
 * {@code maxPartners} partners are kept per edge, the ones with the highest compatibility.
 * <p>
 * When bucket ids are given, only edges in the same bucket are candidates. Lists are computed per
 * edge independently, so with a cap they are not necessarily symmetric.
 */
final class CompatibilityLists {

	final int[][] partners;
	final float[][] scores;

	private CompatibilityLists(int[][] partners, float[][] scores) {
		this.partners = partners;
		this.scores = scores;
	}

	long pairCount() {
		long n = 0;
		for (int[] p : partners)
			if (p != null)
				n += p.length;
		return n / 2;
	}

	/**
	 * @param x0 normalized source x per edge (and so on for y0, x1, y1)
	 * @param active false for edges that take no part (zero length)
	 * @param buckets bucket id per edge, or null for all-pairs
	 * @return the lists, or null if cancelled
	 */
	static CompatibilityLists compute(double[] x0, double[] y0, double[] x1, double[] y1, boolean[] active,
			int[] buckets, double threshold, int maxPartners, BundlingProgress progress, double progressFrom,
			double progressTo) {
		int n = x0.length;
		int[][] partners = new int[n][];
		float[][] scores = new float[n][];

		// Candidate sets: everyone, or the members of each bucket
		int[] all = null;
		Map<Integer, int[]> members = null;
		if (buckets == null) {
			all = IntStream.range(0, n).filter(i -> active[i]).toArray();
		} else {
			Map<Integer, List<Integer>> groups = new HashMap<>();
			for (int i = 0; i < n; i++)
				if (active[i])
					groups.computeIfAbsent(buckets[i], k -> new ArrayList<>()).add(i);
			members = new HashMap<>();
			for (Map.Entry<Integer, List<Integer>> e : groups.entrySet())
				members.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
		}
		final int[] allCandidates = all;
		final Map<Integer, int[]> bucketMembers = members;
		final int[] empty = new int[0];
		final float[] emptyScores = new float[0];

		AtomicInteger done = new AtomicInteger();
		int reportEvery = Math.max(1, n / 100);

		IntStream.range(0, n).parallel().forEach(i -> {
			if (progress.isCancelled())
				return;
			if (!active[i]) {
				partners[i] = empty;
				scores[i] = emptyScores;
				return;
			}
			int[] candidates = buckets == null ? allCandidates : bucketMembers.get(buckets[i]);
			int[] buf = new int[Math.min(64, maxPartners)];
			float[] sc = new float[buf.length];
			int cnt = 0;
			int worst = -1; // index of the lowest score once the buffer is full

			for (int j : candidates) {
				if (j == i)
					continue;
				double c = EdgeCompatibility.total(x0[i], y0[i], x1[i], y1[i], x0[j], y0[j], x1[j], y1[j], threshold);
				if (c <= 0)
					continue;
				double cos = EdgeCompatibility.signedCosine(x0[i], y0[i], x1[i], y1[i], x0[j], y0[j], x1[j], y1[j]);
				int enc = cos >= 0 ? j : ~j;

				if (cnt < maxPartners) {
					if (cnt == buf.length) {
						int len = Math.min(maxPartners, cnt * 2);
						buf = Arrays.copyOf(buf, len);
						sc = Arrays.copyOf(sc, len);
					}
					buf[cnt] = enc;
					sc[cnt] = (float) c;
					cnt++;
					if (cnt == maxPartners)
						worst = worstIndex(sc, cnt);
				} else if (c > sc[worst]) {
					buf[worst] = enc;
					sc[worst] = (float) c;
					worst = worstIndex(sc, cnt);
				}
			}
			partners[i] = Arrays.copyOf(buf, cnt);
			scores[i] = Arrays.copyOf(sc, cnt);

			int d = done.incrementAndGet();
			if (d % reportEvery == 0)
				progress.report(progressFrom + (progressTo - progressFrom) * d / n,
						"Computing edge compatibility (" + d + "/" + n + ")");
		});

		if (progress.isCancelled())
			return null;
		return new CompatibilityLists(partners, scores);
	}

	private static int worstIndex(float[] sc, int cnt) {
		int w = 0;
		for (int q = 1; q < cnt; q++)
			if (sc[q] < sc[w])
				w = q;
		return w;
	}
}
