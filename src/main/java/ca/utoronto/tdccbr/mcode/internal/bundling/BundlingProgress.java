package ca.utoronto.tdccbr.mcode.internal.bundling;

/**
 * Progress and cancellation hook for the bundling engine. Implementations must be thread-safe;
 * {@link #isCancelled()} is polled from worker threads.
 */
public interface BundlingProgress {

	BundlingProgress NONE = new BundlingProgress() {
	};

	/** @return true to stop the computation as soon as possible */
	default boolean isCancelled() {
		return false;
	}

	/**
	 * @param fraction completed fraction of the whole computation, in [0, 1]
	 * @param status short human-readable description of the current step
	 */
	default void report(double fraction, String status) {
	}
}
