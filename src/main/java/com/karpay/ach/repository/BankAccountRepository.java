package com.karpay.ach.repository;

import com.karpay.ach.domain.BankAccount;
import com.karpay.ach.domain.enums.AccountType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    Optional<BankAccount> findByCustomerIdAndBankCodeAndAccountNumberAndAccountType(
            UUID customerId, String bankCode, String accountNumber, AccountType accountType);
}
