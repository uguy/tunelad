package org.tunelad.infrastructure;

import org.springframework.core.annotation.AliasFor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Like {@code @ApplicationModuleListener} (asynchronous, after the publisher's commit, tracked by the Event
 * Publication Registry), but without the blocking transaction around the method.
 * <p>
 * {@code @ApplicationModuleListener} runs in a {@code REQUIRES_NEW} JDBC transaction, which holds a connection of the
 * small JDBC pool for as long as the method runs. A listener that waits on slow work (an HTTP source, ffmpeg, the
 * identification sidecar) and only touches R2DBC would starve the pool, and the registry with it, as soon as a
 * burst of uploads queues a few of them. The registry needs a connection only to mark the event as handled.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Async
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TransactionalEventListener
public @interface SlowModuleListener {

    @AliasFor(annotation = TransactionalEventListener.class, attribute = "phase")
    TransactionPhase phase() default TransactionPhase.AFTER_COMMIT;

    @AliasFor(annotation = TransactionalEventListener.class, attribute = "fallbackExecution")
    boolean fallbackExecution() default true;
}
