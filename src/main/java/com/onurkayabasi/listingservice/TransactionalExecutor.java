package com.onurkayabasi.listingservice;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** Executes application work atomically without exposing infrastructure transaction APIs. */
public interface TransactionalExecutor {
  /**
   * Executes {@code work} once, synchronously, in a transaction and returns its result only after a
   * successful commit. All repository and outbox operations invoked by the callback must share that
   * transaction; acquired locks remain held until it ends.
   *
   * <p>If work fails with a runtime exception or error, the transaction must roll back and the
   * failure must propagate. Commit failures must also propagate. Implementations must not retry the
   * callback implicitly. Callers must keep nontransactional side effects outside the callback and
   * must not nest calls to this boundary.
   *
   * @param work application operation, whose result may be null
   * @return the committed operation's result
   */
  <T extends @Nullable Object> T execute(Supplier<T> work);
}
