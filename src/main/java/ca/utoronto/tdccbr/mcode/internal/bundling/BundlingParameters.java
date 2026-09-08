package ca.utoronto.tdccbr.mcode.internal.bundling;

/**
 * Parameters of the force-directed edge bundling engine. Immutable; use {@link #builder()} or
 * {@link #defaults()}.
 * <p>
 * Coordinates are normalized to the unit square inside the engine, so {@code stepSize} is a fraction
 * of the drawing extent and does not depend on the scale of the input coordinates.
 *
 * @param stiffness global spring constant K; higher values keep edges straighter
 * @param stepSize initial step size S0 (fraction of the normalized extent per iteration)
 * @param cycles number of refinement cycles C
 * @param iterations iterations in the first cycle I0
 * @param iterationDecay factor applied to the iteration count after each cycle
 * @param subdivisions interior subdivision points per edge in the first cycle P0
 * @param subdivisionRate factor applied to the subdivision count after each cycle
 * @param compatibilityThreshold minimum total compatibility for two edges to interact
 * @param maxPartners maximum number of compatible partners kept per edge (the most compatible ones)
 * @param inverseSquare use the inverse-square attraction model instead of inverse-linear
 * @param softening distance, as a fraction of the drawing extent, below which partner points attract
 *        with about the same weight; prevents already-merged partners from dominating the pull
 * @param smoothing amount of Gaussian smoothing applied to the final polylines, 0 (none) to 1
 */
public record BundlingParameters(
		double stiffness,
		double stepSize,
		int cycles,
		int iterations,
		double iterationDecay,
		int subdivisions,
		int subdivisionRate,
		double compatibilityThreshold,
		int maxPartners,
		boolean inverseSquare,
		double softening,
		double smoothing
) {

	public static final double DEFAULT_STIFFNESS = 0.1;
	public static final double DEFAULT_STEP_SIZE = 0.04;
	public static final int DEFAULT_CYCLES = 6;
	public static final int DEFAULT_ITERATIONS = 50;
	public static final double DEFAULT_ITERATION_DECAY = 2.0 / 3.0;
	public static final int DEFAULT_SUBDIVISIONS = 1;
	public static final int DEFAULT_SUBDIVISION_RATE = 2;
	public static final double DEFAULT_COMPATIBILITY_THRESHOLD = 0.6;
	public static final int DEFAULT_MAX_PARTNERS = 100;
	public static final boolean DEFAULT_INVERSE_SQUARE = false;
	public static final double DEFAULT_SOFTENING = 0.05;
	public static final double DEFAULT_SMOOTHING = 0.0;

	public BundlingParameters {
		if (!(stiffness > 0))
			throw new IllegalArgumentException("stiffness must be > 0: " + stiffness);
		if (!(stepSize > 0 && stepSize <= 1))
			throw new IllegalArgumentException("stepSize must be in (0, 1]: " + stepSize);
		if (cycles < 1)
			throw new IllegalArgumentException("cycles must be >= 1: " + cycles);
		if (iterations < 1)
			throw new IllegalArgumentException("iterations must be >= 1: " + iterations);
		if (!(iterationDecay > 0 && iterationDecay <= 1))
			throw new IllegalArgumentException("iterationDecay must be in (0, 1]: " + iterationDecay);
		if (subdivisions < 1)
			throw new IllegalArgumentException("subdivisions must be >= 1: " + subdivisions);
		if (subdivisionRate < 1)
			throw new IllegalArgumentException("subdivisionRate must be >= 1: " + subdivisionRate);
		if (!(compatibilityThreshold >= 0 && compatibilityThreshold <= 1))
			throw new IllegalArgumentException("compatibilityThreshold must be in [0, 1]: " + compatibilityThreshold);
		if (maxPartners < 1)
			throw new IllegalArgumentException("maxPartners must be >= 1: " + maxPartners);
		if (!(softening > 0 && softening <= 1))
			throw new IllegalArgumentException("softening must be in (0, 1]: " + softening);
		if (!(smoothing >= 0 && smoothing <= 1))
			throw new IllegalArgumentException("smoothing must be in [0, 1]: " + smoothing);
	}

	public static BundlingParameters defaults() {
		return builder().build();
	}

	public static Builder builder() {
		return new Builder();
	}

	public Builder toBuilder() {
		var b = new Builder();
		b.stiffness = stiffness;
		b.stepSize = stepSize;
		b.cycles = cycles;
		b.iterations = iterations;
		b.iterationDecay = iterationDecay;
		b.subdivisions = subdivisions;
		b.subdivisionRate = subdivisionRate;
		b.compatibilityThreshold = compatibilityThreshold;
		b.maxPartners = maxPartners;
		b.inverseSquare = inverseSquare;
		b.softening = softening;
		b.smoothing = smoothing;
		return b;
	}

	/** Number of interior subdivision points after the last cycle. */
	public int finalSubdivisions() {
		int p = subdivisions;
		for (int c = 1; c < cycles; c++)
			p *= subdivisionRate;
		return p;
	}

	/** Total number of simulation iterations over all cycles. */
	public int totalIterations() {
		int total = 0;
		double it = iterations;
		for (int c = 0; c < cycles; c++) {
			total += Math.max(1, (int) it);
			it *= iterationDecay;
		}
		return total;
	}

	public static final class Builder {
		private double stiffness = DEFAULT_STIFFNESS;
		private double stepSize = DEFAULT_STEP_SIZE;
		private int cycles = DEFAULT_CYCLES;
		private int iterations = DEFAULT_ITERATIONS;
		private double iterationDecay = DEFAULT_ITERATION_DECAY;
		private int subdivisions = DEFAULT_SUBDIVISIONS;
		private int subdivisionRate = DEFAULT_SUBDIVISION_RATE;
		private double compatibilityThreshold = DEFAULT_COMPATIBILITY_THRESHOLD;
		private int maxPartners = DEFAULT_MAX_PARTNERS;
		private boolean inverseSquare = DEFAULT_INVERSE_SQUARE;
		private double softening = DEFAULT_SOFTENING;
		private double smoothing = DEFAULT_SMOOTHING;

		private Builder() {
		}

		public Builder stiffness(double v) { stiffness = v; return this; }
		public Builder stepSize(double v) { stepSize = v; return this; }
		public Builder cycles(int v) { cycles = v; return this; }
		public Builder iterations(int v) { iterations = v; return this; }
		public Builder iterationDecay(double v) { iterationDecay = v; return this; }
		public Builder subdivisions(int v) { subdivisions = v; return this; }
		public Builder subdivisionRate(int v) { subdivisionRate = v; return this; }
		public Builder compatibilityThreshold(double v) { compatibilityThreshold = v; return this; }
		public Builder maxPartners(int v) { maxPartners = v; return this; }
		public Builder inverseSquare(boolean v) { inverseSquare = v; return this; }
		public Builder softening(double v) { softening = v; return this; }
		public Builder smoothing(double v) { smoothing = v; return this; }

		public BundlingParameters build() {
			return new BundlingParameters(stiffness, stepSize, cycles, iterations, iterationDecay, subdivisions,
					subdivisionRate, compatibilityThreshold, maxPartners, inverseSquare, softening, smoothing);
		}
	}
}
