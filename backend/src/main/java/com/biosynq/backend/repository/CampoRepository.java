package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Campo;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "campi" 
public interface CampoRepository extends JpaRepository<Campo, Long> {
}