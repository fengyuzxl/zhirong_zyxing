package com.zhirong.brain.flow;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.*;

/** Read-only evidence for one selected business, scoped to the signed-in enterprise. */
@RestController
@RequestMapping("/api/flow")
public class BusinessProcessTraceController {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    public BusinessProcessTraceController(JdbcTemplate jdbc, AuthService auth) { this.jdbc=jdbc;this.auth=auth; }
    private AuthService.LoginSession session(String authorization) {
        var s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员","普通用户");return s;
    }
    private Map<String,Object> one(String sql,Object...args) {
        var rows=jdbc.queryForList(sql,args);
        if(rows.isEmpty()) throw new IllegalArgumentException("业务不存在或无权查看，请重新选择本企业业务");
        return rows.get(0);
    }
    @GetMapping("/payment/{id}")
    public ApiResponse<Map<String,Object>> payment(@PathVariable long id,@RequestHeader(value="Authorization",required=false)String authorization) {
        var s=session(authorization);boolean admin=s.roles().contains("企业管理员");
        var order=one("""
            SELECT o.id,o.order_no AS orderNo,o.status,o.payable_id AS payableId,o.amount,o.currency,
                   o.settlement_amount AS settlementAmount,o.funding_application_id AS fundingApplicationId,
                   o.created_by AS createdBy,o.purpose,p.partner_name AS payeeName
            FROM payment_order o JOIN business_partner p ON p.id=o.payee_partner_id
            WHERE o.enterprise_id=? AND o.id=?
            """+(admin?"":" AND o.created_by=?"),admin?new Object[]{s.enterpriseId(),id}:new Object[]{s.enterpriseId(),id,s.userId()});
        Map<String,Object> result=new LinkedHashMap<>();result.put("order",order);
        result.put("payable",jdbc.queryForList("SELECT id,business_no AS businessNo,currency,total_amount AS totalAmount,settled_amount AS settledAmount,status FROM receivable_payable WHERE enterprise_id=? AND id=?",s.enterpriseId(),order.get("payableId")));
        result.put("transactions",jdbc.queryForList("SELECT id,transaction_no AS transactionNo,channel_transaction_no AS channelTransactionNo,status,callback_verified AS callbackVerified FROM payment_transaction WHERE enterprise_id=? AND order_id=? ORDER BY id DESC",s.enterpriseId(),id));
        result.put("cash",jdbc.queryForList("SELECT c.id,c.transaction_no AS transactionNo,c.amount,c.source_origin AS sourceOrigin,c.source_reference AS sourceReference,c.verified_at AS verifiedAt FROM cash_transaction c JOIN payment_transaction t ON t.id=c.source_id AND c.source_type='PAYMENT' WHERE c.enterprise_id=? AND t.enterprise_id=? AND t.order_id=?",s.enterpriseId(),s.enterpriseId(),id));
        result.put("reconciliation",jdbc.queryForList("""
            SELECT d.id,b.batch_no AS batchNo,d.difference_type AS differenceType,d.status,d.handle_comment AS handleComment,
                   d.platform_amount AS platformAmount,d.channel_amount AS channelAmount
            FROM reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id
            LEFT JOIN payment_transaction t ON t.id=d.transaction_id
            LEFT JOIN channel_statement st ON st.id=d.statement_id
            WHERE b.enterprise_id=? AND ((t.enterprise_id=? AND t.order_id=?) OR (st.enterprise_id=? AND st.order_no=?)) ORDER BY d.id DESC
            """,s.enterpriseId(),s.enterpriseId(),id,s.enterpriseId(),order.get("orderNo")));
        result.put("risks",jdbc.queryForList("SELECT id,rule_code AS ruleCode,risk_level AS riskLevel,reason_text AS reasonText,status,disposition FROM payment_risk_event WHERE enterprise_id=? AND order_id=? ORDER BY id DESC",s.enterpriseId(),id));
        result.put("checkout",jdbc.queryForList("SELECT id,checkout_no AS checkoutNo,state,expires_at AS expiresAt,(expires_at>CURRENT_TIMESTAMP(3)) AS valid FROM payment_checkout WHERE enterprise_id=? AND order_id=? AND state='PENDING' ORDER BY id DESC LIMIT 1",s.enterpriseId(),id));
        return ApiResponse.ok(result);
    }
    @PostMapping("/payment/{id}/differences/{detailId}/resolve")
    @Transactional
    public ApiResponse<Void> resolveDifference(@PathVariable long id,@PathVariable long detailId,
            @RequestHeader(value="Authorization",required=false)String authorization,@Valid @RequestBody DifferenceResolution request) {
        var s=session(authorization);auth.requireAnyRole(s,"企业管理员");
        String comment="核验依据："+request.evidence().trim()+"；处理说明："+request.comment().trim();
        int updated=jdbc.update("""
            UPDATE reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id
            JOIN payment_order o ON o.id=? AND o.enterprise_id=b.enterprise_id
            LEFT JOIN payment_transaction t ON t.id=d.transaction_id
            LEFT JOIN channel_statement st ON st.id=d.statement_id
            SET d.status='RESOLVED',d.handled_by=?,d.handled_at=CURRENT_TIMESTAMP(3),d.handle_comment=?
            WHERE b.enterprise_id=? AND ((t.enterprise_id=? AND t.order_id=o.id) OR (st.enterprise_id=? AND st.order_no=o.order_no)) AND d.id=?
              AND d.status='OPEN' AND d.difference_type<>'MATCHED'
            """,id,s.userId(),comment,s.enterpriseId(),s.enterpriseId(),s.enterpriseId(),detailId);
        if(updated!=1)throw new IllegalArgumentException("本笔订单下没有可处理的该项差异，或差异已处理");
        auth.writeAudit(s.enterpriseId(),s.userId(),"FLOW","RESOLVE_RECONCILIATION_DIFFERENCE","reconciliation_detail",String.valueOf(detailId),"SUCCESS","workflow","{}");
        return ApiResponse.ok(null);
    }
    public record DifferenceResolution(@NotBlank @Size(max=100) String evidence,@NotBlank @Size(max=350) String comment) {}
    @GetMapping("/financing/{id}")
    public ApiResponse<Map<String,Object>> financing(@PathVariable long id,@RequestHeader(value="Authorization",required=false)String authorization) {
        var s=session(authorization);Map<String,Object> result=new LinkedHashMap<>();
        result.put("application",one("SELECT id,application_no AS applicationNo,need_id AS needId,apply_amount AS applyAmount,status,review_comment AS reviewComment FROM financing_application WHERE enterprise_id=? AND id=?",s.enterpriseId(),id));
        result.put("cash",jdbc.queryForList("SELECT id,transaction_no AS transactionNo,amount,source_origin AS sourceOrigin,source_reference AS sourceReference,verified_at AS verifiedAt FROM cash_transaction WHERE enterprise_id=? AND source_type='FINANCING' AND source_id=?",s.enterpriseId(),id));
        result.put("fundedPayments",jdbc.queryForList("""
            SELECT o.id,o.order_no AS orderNo,o.status,o.amount,o.currency,o.purpose,
                   u.allocation_amount AS allocationAmount,t.transaction_no AS paymentTransactionNo,
                   c.transaction_no AS cashTransactionNo,
                   (SELECT COUNT(*) FROM reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id
                    WHERE b.enterprise_id=o.enterprise_id AND d.transaction_id=t.id AND d.status<>'RESOLVED') AS openDifferenceCount,
                   (SELECT COUNT(*) FROM payment_risk_event r
                    WHERE r.enterprise_id=o.enterprise_id AND r.order_id=o.id AND r.status IN ('OPEN','REVIEWING')) AS openRiskCount
            FROM payment_order o
            LEFT JOIN fund_usage_allocation u ON u.payment_order_id=o.id AND u.status='CONFIRMED'
            LEFT JOIN payment_transaction t ON t.order_id=o.id AND t.enterprise_id=o.enterprise_id AND t.status='SUCCESS'
            LEFT JOIN cash_transaction c ON c.enterprise_id=o.enterprise_id AND c.source_type='PAYMENT' AND c.source_id=t.id
            WHERE o.enterprise_id=? AND o.funding_application_id=?
            ORDER BY o.updated_at DESC,o.id DESC
            """,s.enterpriseId(),id));
        result.put("progress",jdbc.queryForList("SELECT p.id,p.to_status AS toStatus,p.comment_text AS commentText,p.operated_at AS operatedAt FROM financing_application_progress p JOIN financing_application a ON a.id=p.application_id WHERE a.enterprise_id=? AND a.id=? ORDER BY p.id",s.enterpriseId(),id));
        return ApiResponse.ok(result);
    }
    @GetMapping("/equity/{id}")
    public ApiResponse<Map<String,Object>> equity(@PathVariable long id,@RequestHeader(value="Authorization",required=false)String authorization) {
        var s=session(authorization);Map<String,Object> result=new LinkedHashMap<>();
        result.put("event",one("SELECT id,event_no AS eventNo,event_name AS eventName,status,target_amount AS targetAmount,raised_amount AS raisedAmount FROM equity_financing_event WHERE enterprise_id=? AND id=?",s.enterpriseId(),id));
        result.put("investments",jdbc.queryForList("SELECT i.id,i.investor_user_id AS investorUserId,i.amount,i.equity_percent AS equityPercent,i.status FROM equity_investment i JOIN equity_financing_event e ON e.id=i.event_id WHERE e.enterprise_id=? AND e.id=? AND i.investor_user_id=? ORDER BY i.id DESC",s.enterpriseId(),id,s.userId()));
        result.put("cash",jdbc.queryForList("SELECT c.id,c.source_id AS investmentId,c.transaction_no AS transactionNo,c.amount,c.source_origin AS sourceOrigin,c.source_reference AS sourceReference FROM cash_transaction c JOIN equity_investment i ON i.id=c.source_id AND c.source_type='EQUITY' JOIN equity_financing_event e ON e.id=i.event_id WHERE c.enterprise_id=? AND e.enterprise_id=? AND e.id=? AND i.investor_user_id=?",s.enterpriseId(),s.enterpriseId(),id,s.userId()));
        return ApiResponse.ok(result);
    }
}
