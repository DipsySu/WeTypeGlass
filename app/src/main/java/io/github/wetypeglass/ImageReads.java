package io.github.wetypeglass;

import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** One provider can ignore cancellation. Leave room for a replacement,
 * without retaining a queue of abandoned documents or starting more workers. */
final class ImageReads {
    private ImageReads() {}

    static ThreadPoolExecutor workers() {
        return new ThreadPoolExecutor(0,2,30L,TimeUnit.SECONDS,new SynchronousQueue<>());
    }
}
