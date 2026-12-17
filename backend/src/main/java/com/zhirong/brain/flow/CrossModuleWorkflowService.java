package com.zhirong.brain.flow;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Shared funding allocation for the financing-disbursement -> payment -> finance workflow. */
@Service
public class CrossModuleWorkflowService {
    private final JdbcTemplate jdbc;

    public CrossModuleWorkflowService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Map<String, Object>> availableFundingSources(long enterpriseId) {
        return jdbc.queryForList("""
                SELECT a.id,a.application_no AS applicationNo,a.apply_amount AS disbursedAmount,n.need_no AS needNo,
                  COALESCE(SUM(CASE WHEN u.status='CONFIRMED' THEN u.allocation_amount ELSE 0 END),0) AS allocatedAmount,
                  a.apply_amount-COALESCE(SUM(CASE WHEN u.status='CONFIRMED' THEN u.allocation_amount ELSE 0 END),0) AS availableAmount
                FROM financing_application a JOIN financing_need n ON n.id=a.need_id
                LEFT JOIN fund_usage_allocation u ON u.financing_application_id=a.id
                WHERE a.enterprise_id=? AND a.status='DISBURSED'
                GROUP BY a.id,a.application_no,a.apply_amount,n.need_no
                HAVING availableAmount > 0
                ORDER BY a.completed_at DESC,a.id DESC
                """, enterpriseId);
    }

    public void assertAvailable(long enterpriseId, long applicationId, BigDecimal amount) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT a.apply_amount AS disbursedAmount,
                  COALESCE(SUM(CASE WHEN u.status='CONFIRMED' THEN u.allocation_amount ELSE 0 END),0) AS allocatedAmount
                FROM financing_application a LEFT JOIN fund_usage_allocation u ON u.financing_application_id=a.id
                WHERE a.id=? AND a.enterprise_id=? AND a.status='DISBURSED' GROUP BY a.id,a.apply_amount
                """, applicationId, enterpriseId);
        if (rows.isEmpty()) throw new IllegalArgumentException("请选择已确认放款的融资申请作为资金来源");
        Map<String, Object> row = rows.get(0);
        BigDecimal available = number(row.get("disbursedAmount")).subtract(number(row.get("allocatedAmount")));
        if (available.compareTo(amount) < 0) throw new IllegalArgumentException("关联融资的可用余额不足，无法覆盖本次支付结算金额");
    }

    public void allocateConfirmedPayment(long enterpriseId, long operatorId, long applicationId, long orderId, long transactionId, BigDecimal amount) {
        List<Map<String, Object>> apps = jdbc.queryForList("SELECT application_no AS applicationNo FROM financing_application WHERE id=? AND enterprise_id=? AND status='DISBURSED'", applicationId, enterpriseId);
        if (apps.isEmpty()) throw new IllegalArgumentException("关联融资申请尚未确认放款，不能用于支付");
        assertAvailable(enterpriseId, applicationId, amount);
        jdbc.update("INSERT IGNORE INTO fund_usage_allocation(enterprise_id,financing_application_id,payment_order_id,payment_transaction_id,allocation_amount,status) VALUES(?,?,?,?,?,'CONFIRMED')", enterpriseId, applicationId, orderId, transactionId, amount);
        String applicationNo = String.valueOf(apps.get(0).get("applicationNo"));
        jdbc.update("INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no) VALUES(?,?,?,?,?,?,?)", enterpriseId,"FINANCING_APPLICATION",applicationId,"PAYMENT_ORDER",orderId,"FUNDS_PAYMENT",applicationNo);
        jdbc.update("INSERT IGNORE INTO business_flow_link(enterprise_id,source_type,source_id,target_type,target_id,link_type,business_no) VALUES(?,?,?,?,?,?,?)", enterpriseId,"PAYMENT_ORDER",orderId,"FINANCING_APPLICATION",applicationId,"USES_DISBURSED_FUNDS",applicationNo);
        jdbc.update("INSERT INTO audit_log(enterprise_id,user_id,module_code,action_code,object_type,object_id,result_status,risk_level,ip_address,detail_json) VALUES(?,?, 'FLOW','ALLOCATE_FINANCING_TO_PAYMENT','payment_order',?,'SUCCESS','LOW','system',JSON_OBJECT('financingApplicationId',?,'amount',?))", enterpriseId,operatorId,String.valueOf(orderId),applicationId,amount);
    }

    private BigDecimal number(Object value) { return value == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(value)); }
}
