package com.zhirong.brain.system.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.domain.Enterprise;
import com.zhirong.brain.system.repository.EnterpriseRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/system/enterprises")
public class EnterpriseController {
    private final EnterpriseRepository repository;

    public EnterpriseController(EnterpriseRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public ApiResponse<List<Enterprise>> listActiveEnterprises() {
        return ApiResponse.ok(repository.findAllByStatusOrderByIdAsc("ACTIVE"));
    }
}

