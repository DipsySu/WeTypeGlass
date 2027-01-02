package io.github.wetypeglass;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** A stuck document provider must not make all future choices wait behind it. */
public final class ImageReadsTest {
    public static void main(String[] args) throws Exception {
        ThreadPoolExecutor pool = ImageReads.workers();
        CountDownLatch ready = new CountDownLatch(2), release = new CountDownLatch(1);
        Runnable blocked = () -> {
            ready.countDown();
            try { release.await(); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        };
        try {
            Future<?> first = pool.submit(blocked);
            Future<?> retry = pool.submit(blocked);
            assert ready.await(5,TimeUnit.SECONDS);
            try {
                pool.submit(blocked);
                throw new AssertionError("accepted a backlog of abandoned image requests");
            } catch (RejectedExecutionException expected) {
                assert pool.getQueue().isEmpty();
            }
            release.countDown();
            first.get(5,TimeUnit.SECONDS);
            retry.get(5,TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
            assert pool.awaitTermination(5,TimeUnit.SECONDS);
        }
    }
}
