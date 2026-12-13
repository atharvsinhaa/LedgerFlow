package com.atharvsinha.ledgerflow.account;

import com.atharvsinha.ledgerflow.common.Currency;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /**
     * SELECT ... FOR UPDATE: takes a row lock that is held until the surrounding transaction ends,
     * so two concurrent transfers touching the same account run one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    List<Account> findByOwnerIdOrderByCreatedAtAsc(UUID ownerId);

    Page<Account> findByAccountType(AccountType accountType, Pageable pageable);

    boolean existsByOwnerIdAndCurrency(UUID ownerId, Currency currency);

    /** Scalar query on purpose: it does not load entities into the persistence context. */
    @Query("select a.id from Account a where a.accountType = :type and a.currency = :currency")
    Optional<UUID> findIdByTypeAndCurrency(@Param("type") AccountType type, @Param("currency") Currency currency);

    @Query("select a.id from Account a where a.accountType = :type")
    List<UUID> findIdsByType(@Param("type") AccountType type);

    @Query("select a.currency as currency, sum(a.balance) as total from Account a group by a.currency")
    List<CurrencyTotal> sumBalancesByCurrency();

    @Query("select a.id as accountId, a.balance as balance from Account a")
    List<AccountBalance> findAllBalances();

    interface CurrencyTotal {
        Currency getCurrency();

        BigDecimal getTotal();
    }

    interface AccountBalance {
        UUID getAccountId();

        BigDecimal getBalance();
    }
}
