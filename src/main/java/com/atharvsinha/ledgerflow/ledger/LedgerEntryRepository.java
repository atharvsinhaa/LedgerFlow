package com.atharvsinha.ledgerflow.ledger;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    /** Fetches the parent transaction in the same query (avoids the N+1 problem). */
    @EntityGraph(attributePaths = "transaction")
    Page<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    List<LedgerEntry> findByTransactionId(UUID transactionId);

    @Query("select e.accountId as accountId, sum(e.amount) as total from LedgerEntry e "
            + "where e.direction = :direction group by e.accountId")
    List<AccountTotal> sumByAccountAndDirection(@Param("direction") EntryDirection direction);

    interface AccountTotal {
        UUID getAccountId();

        BigDecimal getTotal();
    }
}
