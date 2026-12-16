package com.example.bankapp.repository;

import com.example.bankapp.model.SavingsAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SavingsAccountRepository extends JpaRepository<SavingsAccount, Long> {
    Optional<SavingsAccount> findByOwnerId(Long ownerId);
}
