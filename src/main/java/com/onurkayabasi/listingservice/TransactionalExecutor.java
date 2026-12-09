package com.onurkayabasi.listingservice;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

public interface TransactionalExecutor {
  /**
   * Executes the callback once, synchronously, returning only after commit. Repository and outbox
   * operations share the transaction and hold locks until it ends.
   *
   * <p>Runtime exceptions and errors roll back and propagate. Commit failures propagate without
   * retrying the callback. Nested calls and nontransactional side effects are not allowed.
   *
   * @param work callback whose result may be null
   */
  <T extends @Nullable Object> T execute(Supplier<T> work);
}
