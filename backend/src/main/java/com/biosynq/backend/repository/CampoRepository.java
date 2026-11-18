package com.biosynq.backend.repository;

import com.biosynq.backend.entity.Campo;
import org.springframework.data.jpa.repository.JpaRepository;

// legge e scrive sulla tabella "campi" (i grandi appezzamenti di terra su cui poggiano una o più stazioni di cui si conosce nome, perimetro, ecc)
public interface CampoRepository extends JpaRepository<Campo, Long> {
}