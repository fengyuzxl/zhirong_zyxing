package com.zhirong.brain.system.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "enterprise")
public class Enterprise {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "enterprise_code", nullable = false, length = 32)
    private String enterpriseCode;

    @Column(name = "enterprise_name", nullable = false, length = 120)
    private String enterpriseName;

    @Column(name = "credit_code", length = 32)
    private String creditCode;

    @Column(name = "industry_code", length = 32)
    private String industryCode;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Enterprise() {
    }

    public Long getId() { return id; }
    public String getEnterpriseCode() { return enterpriseCode; }
    public String getEnterpriseName() { return enterpriseName; }
    public String getCreditCode() { return creditCode; }
    public String getIndustryCode() { return industryCode; }
    public String getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}

