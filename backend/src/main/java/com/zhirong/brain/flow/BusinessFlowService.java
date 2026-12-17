package com.zhirong.brain.flow;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Links completed operational events to finance, audit and immediate financial risk signals. */
@Service
public class BusinessFlowService {
    private final JdbcTemplate jdbc;

    public BusinessFlowService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Idempotent: retries never create a second cash transaction for one source event. */
    public long recordCashFlow(long enterpriseId, long operatorId, String sourceType, long sourceId,
                               String businessNo, String direction, BigDecimal amount, String currency,
                               String categoryCode, Long partnerId, String remark) {
        List<Long> existing = jdbc.queryForList(
                "SELECT id FROM cash_transaction WHERE enterprise_id=? AND source_type=? AND source_id=? LIMIT 1",
                Long.class, enterpriseId, sourceType, sourceId);
        if (!existing.isEmpty()) return existing.get(0);

        String targetCurrency = currency == null || currency.isBlank() ? "CNY" : currency;
        List<Long> accounts = jdbc.queryForList("""
                SELECT id FROM finance_account
                WHERE enterprise_id=? AND status='ACTIVE' AND currency=?
                ORDER BY CASE account_type WHEN 'BANK' THEN 0 WHEN 'CASH' THEN 1 ELSE 2 END,id LIMIT 1
                """, Long.class, enterpriseId, targetCurrency);
        if (accounts.isEmpty()) accounts = jdbc.queryForList("""
                SELECT id FROM finance_account WHERE enterprise_id=? AND status='ACTIVE'
                ORDER BY CASE account_type WHEN 'BANK' THEN 0 WHEN 'CASH' THEN 1 ELSE 2 END,id LIMIT 1
                """, Long.class, enterpriseId);
        if (accounts.isEmpty()) throw new IllegalArgumentException("请先在财务基础资料中维护可用资金账户，再确认该业务入账");

        String transactionNo = "FLOW-" + sourceType + "-" + sourceId;
        jdbc.update("""
                INSERT INTO cash_transaction
                (enterprise_id,account_id,transaction_no,transaction_date,direction,category_code,partner_id,amount,currency,source_type,source_origin,source_reference,verified_at,source_id,status,remark,created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?, 'SYSTEM_WORKFLOW', ?, CURRENT_TIMESTAMP(3), ?,'CONFIRMED',?,?)
                """, enterpriseId, accounts.get(0), transactionNo, LocalDate.now(), direction, categoryCode,
                partnerId, amount, targetCurrency, sourceType, "已确认的 "+sourceType+" 业务 "+businessNo+" 自动入账", sourceId, remark, operatorId);
        Long cashId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        long financialId = cashId == null ? 0 : cashId;
        jdbc.update("""
                INSERT IGNORE INTO business_flow_link
                (enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no)
                VALUES (?,?,?,?,?,?,?)
                """, enterpriseId, sourceType, sourceId, "CASH_TRANSACTION", financialId, "POSTED_TO_LEDGER", businessNo);
        createImmediateFinancialRisk(enterpriseId, financialId, sourceType, amount, direction, transactionNo);
        writeFlowAudit(enterpriseId, operatorId, sourceType, sourceId, businessNo, transactionNo);
        return financialId;
    }

    /** Completed business events are visible to finance risk monitoring without waiting for a manual batch scan. */
    private void createImmediateFinancialRisk(long enterpriseId, long cashId, String sourceType, BigDecimal amount, String direction, String transactionNo) {
        String type = null;
        String title = null;
        String detail = null;
        if ("OUT".equals(direction) && amount.compareTo(BigDecimal.valueOf(100_000)) >= 0) {
            type = "LARGE_EXPENSE";
            title = "跨模块大额支出预警";
            detail = transactionNo + " 已由支付流程同步，支出 " + amount + " 元，需纳入财务复核。";
        } else if ("FINANCING".equals(sourceType) && amount.compareTo(BigDecimal.valueOf(500_000)) >= 0) {
            type = "LARGE_FINANCING_INFLOW";
            title = "大额融资到账复核";
            detail = transactionNo + " 融资放款到账 " + amount + " 元，建议核验授信材料与到账账户。";
        } else if ("EQUITY".equals(sourceType) && amount.compareTo(BigDecimal.valueOf(500_000)) >= 0) {
            type = "LARGE_EQUITY_INFLOW";
            title = "大额股权到账复核";
            detail = transactionNo + " 股权投资到账 " + amount + " 元，建议核验投资协议与股权结构。";
        }
        if (type == null) return;
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM finance_anomaly WHERE enterprise_id=? AND anomaly_type=? AND source_type='CASH_TRANSACTION' AND source_id=? AND status IN ('OPEN','CONFIRMED')", Integer.class, enterpriseId, type, cashId);
        if (exists == null || exists == 0) jdbc.update("""
                INSERT INTO finance_anomaly (enterprise_id,anomaly_type,source_type,source_id,risk_level,title,detail_text,status)
                VALUES (?,?, 'CASH_TRANSACTION', ?, 'MEDIUM', ?, ?, 'OPEN')
                """, enterpriseId, type, cashId, title, detail);
    }

    private void writeFlowAudit(long enterpriseId, long operatorId, String sourceType, long sourceId, String businessNo, String transactionNo) {
        jdbc.update("""
                INSERT INTO audit_log(enterprise_id,user_id,module_code,action_code,object_type,object_id,result_status,risk_level,ip_address,detail_json)
                VALUES (?,?, 'FLOW','SYNC_TO_FINANCE',?,?, 'SUCCESS','LOW','system',JSON_OBJECT('businessNo',?,'cashTransactionNo',?))
                """, enterpriseId, operatorId, sourceType, String.valueOf(sourceId), businessNo, transactionNo);
    }
}

