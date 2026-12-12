package com.thesis.transfer.transfer;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Fixed-size ThreadPoolExecutor whose size can be reduced or raised between rounds. */
public class ParallelThreadPool implements AutoCloseable {

    private final ThreadPoolExecutor executor;

    public ParallelThreadPool(int threads) {
        AtomicInteger counter = new AtomicInteger();
        executor = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(),
                r -> new Thread(r, "transfer-worker-" + counter.incrementAndGet()));
    }

    public int size() { return executor.getCorePoolSize(); }

    public void resize(int threads) {
        if (threads > executor.getMaximumPoolSize()) {
            executor.setMaximumPoolSize(threads);
            executor.setCorePoolSize(threads);
        } else {
            executor.setCorePoolSize(threads);
            executor.setMaximumPoolSize(threads);
        }
    }

    public <T> CompletionService<T> completionService() { return new ExecutorCompletionService<>(executor); }

    public <T> Future<T> submit(Callable<T> task) { return executor.submit(task); }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(1, TimeUnit.MINUTES)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
