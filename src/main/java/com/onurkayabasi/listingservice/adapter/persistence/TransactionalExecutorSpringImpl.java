package com.onurkayabasi.listingservice.adapter.persistence;

import static org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED;
import static org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive;

import com.onurkayabasi.listingservice.TransactionalExecutor;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Runs synchronous application work on the same Spring-managed connection as jOOQ repositories. */
@Component
final class TransactionalExecutorSpringImpl implements TransactionalExecutor {
  private final TransactionTemplate transactions;

  TransactionalExecutorSpringImpl(PlatformTransactionManager transactionManager) {
    transactions = new TransactionTemplate(transactionManager);
    transactions.setIsolationLevel(ISOLATION_READ_COMMITTED);
  }

  /**
   * Commits before returning, including null results, and rolls back runtime exceptions and errors.
   * Rejects enclosing transactions so that a successful return always represents a completed
   * commit.
   */
  @Override
  public <T extends @Nullable Object> T execute(Supplier<T> work) {
    if (isActualTransactionActive()) {
      throw new IllegalStateException("TransactionalExecutor requires no enclosing transaction");
    }
    return transactions.execute(status -> work.get());
  }
}
