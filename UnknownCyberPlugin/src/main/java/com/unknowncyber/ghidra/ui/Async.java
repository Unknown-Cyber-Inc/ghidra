package com.unknowncyber.ghidra.ui;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import ghidra.util.Msg;
import ghidra.util.Swing;

/**
 * Runs blocking work (network calls) off the Swing thread and delivers the result back on it.
 *
 * <p>Each owner (a panel) keeps one {@code Async}; calling {@link #invalidate()} makes the results of
 * every task started earlier be dropped, so a stale response never overwrites newer state.
 */
public final class Async {

	private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "unknowncyber-api");
		t.setDaemon(true);
		return t;
	});

	private final AtomicInteger generation = new AtomicInteger();
	private final AtomicInteger inFlight = new AtomicInteger();

	public boolean isBusy() {
		return inFlight.get() > 0;
	}

	public void invalidate() {
		generation.incrementAndGet();
	}

	public <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Exception> onError) {
		run(work, onSuccess, onError, null);
	}

	public <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Exception> onError, Runnable onFinished) {
		int gen = generation.get();
		inFlight.incrementAndGet();
		POOL.execute(() -> {
			T result = null;
			Exception failure = null;
			try {
				result = work.call();
			}
			catch (Exception e) {
				failure = e;
			}
			catch (Throwable t) { // never let an Error kill the pool thread silently
				failure = new RuntimeException(t);
			}
			final T r = result;
			final Exception f = failure;
			Swing.runLater(() -> {
				inFlight.decrementAndGet();
				boolean current = gen == generation.get();
				try {
					if (!current) {
						return;
					}
					if (f != null) {
						if (onError != null) {
							onError.accept(f);
						}
						else {
							Msg.error(this, "Unhandled background error", f);
						}
					}
					else if (onSuccess != null) {
						onSuccess.accept(r);
					}
				}
				finally {
					if (onFinished != null && current) {
						onFinished.run();
					}
				}
			});
		});
	}
}
