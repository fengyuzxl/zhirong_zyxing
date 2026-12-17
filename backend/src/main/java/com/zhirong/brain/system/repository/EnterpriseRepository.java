package com.zhirong.brain.system.repository;

import com.zhirong.brain.system.domain.Enterprise;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EnterpriseRepository extends JpaRepository<Enterprise, Long> {
    List<Enterprise> findAllByStatusOrderByIdAsc(String status);
}

