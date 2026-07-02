package com.karpay.ach.repository;

import com.karpay.ach.domain.Fintech;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FintechRepository extends JpaRepository<Fintech, UUID> {
}
