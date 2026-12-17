package com.zhirong.brain.ai.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一的业务洞察底座。它只读取已授权的企业业务数据，不执行支付、审批或放款。
 * 各业务模块通过本服务获得同一口径的规则化 AI 提示，AI 中心负责模型、知识库和审计治理。
 */
@Service
public class AiBusinessInsightService {
    private final JdbcTemplate jdbc;

    public AiBusinessInsightService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Map<String, Object> finance(long enterpriseId) {
        BigDecimal income = money("SELECT COALESCE(SUM(amount),0) FROM cash_transaction WHERE enterprise_id=? AND direction='IN' AND status='CONFIRMED'", enterpriseId);
        BigDecimal expense = money("SELECT COALESCE(SUM(amount),0) FROM cash_transaction WHERE enterprise_id=? AND direction='OUT' AND status='CONFIRMED'", enterpriseId);
        BigDecimal receivable = money("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='RECEIVABLE' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        BigDecimal payable = money("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='PAYABLE' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        int openRisks = count("SELECT COUNT(*) FROM finance_anomaly WHERE enterprise_id=? AND status='OPEN'", enterpriseId);
        List<Map<String,Object>> insights = new ArrayList<>();
        add(insights, expense.compareTo(income) > 0 ? "HIGH" : "NORMAL", "现金流观察",
                "已确认收入 " + yuan(income) + "，已确认支出 " + yuan(expense) + "，经营净额 " + yuan(income.subtract(expense)) + "。",
                expense.compareTo(income) > 0 ? "支出高于收入，建议先查看应付款、付款审批与融资资金保障。" : "经营现金流保持正向，仍应关注预计付款和应收回款节奏。");
        add(insights, receivable.compareTo(payable) > 0 ? "ATTENTION" : "NORMAL", "往来款建议",
                "未结应收 " + yuan(receivable) + "，未结应付 " + yuan(payable) + "。",
                receivable.compareTo(payable) > 0 ? "可优先跟进回款，必要时从应收账款发起融资需求。" : "应付款压力较高时，可结合可用融资资金安排付款。");
        if (openRisks > 0) add(insights, "ATTENTION", "风险待办", "当前有 " + openRisks + " 项未处理财务风险。", "进入风险监测核验流水、凭证或逾期往来，处理结果会保留审计记录。");
        return response("AI 财务经营助手", "基于已确认流水、往来台账与风险事项的规则化辅助分析", insights, enterpriseId);
    }

    public Map<String, Object> financing(long enterpriseId) {
        int cashflowNeeds = count("SELECT COUNT(*) FROM financing_need WHERE enterprise_id=? AND recommendation_source='CASHFLOW_FORECAST' AND status NOT IN ('CLOSED','WITHDRAWN')", enterpriseId);
        int receivableNeeds = count("SELECT COUNT(*) FROM financing_need WHERE enterprise_id=? AND source_business_type='RECEIVABLE' AND status NOT IN ('CLOSED','WITHDRAWN')", enterpriseId);
        int paymentNeeds = count("SELECT COUNT(*) FROM financing_need WHERE enterprise_id=? AND source_business_type='PAYMENT_GAP' AND status NOT IN ('CLOSED','WITHDRAWN')", enterpriseId);
        int pendingApps = count("SELECT COUNT(*) FROM financing_application WHERE enterprise_id=? AND status IN ('SUBMITTED','SUPPLEMENT','REVIEWING')", enterpriseId);
        int rejectedMatches = count("SELECT COUNT(*) FROM financing_match_result WHERE enterprise_id=? AND eligible=0", enterpriseId);
        List<Map<String,Object>> insights = new ArrayList<>();
        add(insights, cashflowNeeds > 0 ? "ATTENTION" : "NORMAL", "现金流融资关联", "当前有 " + cashflowNeeds + " 项需求来自财务现金流预测。", cashflowNeeds > 0 ? "优先核对预测缺口、融资额度和预期放款日，再推进产品评估。" : "当前没有待处理的现金流预测融资需求。");
        add(insights, (receivableNeeds + paymentNeeds) > 0 ? "ATTENTION" : "NORMAL", "业务单据融资关联", "应收融资需求 " + receivableNeeds + " 项，支付资金保障需求 " + paymentNeeds + " 项。", "每项需求均可回溯至应收单或支付订单，申请金额应以关联业务余额为准。");
        add(insights, pendingApps > 0 ? "ATTENTION" : "NORMAL", "申请推进建议", "待审核或待补件的融资申请共 " + pendingApps + " 笔；不满足准入规则的产品匹配 " + rejectedMatches + " 条。", pendingApps > 0 ? "优先补齐材料并确认授信、期限和资金用途；AI 不会替代审批决定。" : "可通过重新评估需求比较产品成本、期限与准入条件。");
        return response("AI 融资顾问", "基于融资需求来源、产品匹配、申请状态和财务关联的规则化辅助分析", insights, enterpriseId);
    }

    public Map<String, Object> payment(long enterpriseId) {
        int pendingReview = count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=? AND status='PAYMENT_REVIEW'", enterpriseId);
        int pendingSubmit = count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=? AND status IN ('CREATED','SUBMITTED')", enterpriseId);
        int openRisks = count("SELECT COUNT(*) FROM payment_risk_event WHERE enterprise_id=? AND status='OPEN'", enterpriseId);
        int differences = count("SELECT COUNT(*) FROM reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id WHERE b.enterprise_id=? AND d.status='OPEN' AND d.difference_type <> 'MATCHED'", enterpriseId);
        BigDecimal fundedAvailable = money("SELECT COALESCE(SUM(a.apply_amount),0)-COALESCE((SELECT SUM(x.allocation_amount) FROM fund_usage_allocation x JOIN financing_application fa ON fa.id=x.financing_application_id WHERE fa.enterprise_id=? AND x.status='CONFIRMED'),0) FROM financing_application a WHERE a.enterprise_id=? AND a.status='DISBURSED'", enterpriseId, enterpriseId);
        List<Map<String,Object>> insights = new ArrayList<>();
        add(insights, pendingReview > 0 ? "HIGH" : "NORMAL", "付款核验提醒", "待管理员确认入账的支付订单 " + pendingReview + " 笔，待提交或待付款订单 " + pendingSubmit + " 笔。", pendingReview > 0 ? "核验渠道回调、付款用途和金额后再确认入账，确认后才同步财务流水和自动对账。" : "可通过订单列表查看待付款订单并进行渠道试算。");
        add(insights, openRisks > 0 || differences > 0 ? "ATTENTION" : "NORMAL", "风控与对账观察", "开放支付风险 " + openRisks + " 项，未解决对账差异 " + differences + " 笔。", openRisks > 0 || differences > 0 ? "优先处理高风险订单和差异明细，再安排后续付款。" : "当前没有待处理的风险或对账差异。");
        add(insights, fundedAvailable.signum() > 0 ? "NORMAL" : "ATTENTION", "融资资金使用", "已放款且尚未占用的融资资金约 " + yuan(fundedAvailable) + "。", fundedAvailable.signum() > 0 ? "创建支付订单时可选择已放款申请作为资金来源，确认付款后会记录资金占用。" : "如付款资金不足，可从支付订单创建资金保障融资需求。");
        return response("AI 支付风控助手", "基于订单状态、风控事件、对账差异与可用融资资金的规则化辅助分析", insights, enterpriseId);
    }

    private Map<String,Object> response(String title, String method, List<Map<String,Object>> insights, long enterpriseId) {
        Map<String,Object> data = new LinkedHashMap<>();
        data.put("title", title); data.put("method", method); data.put("generatedAt", java.time.LocalDateTime.now()); data.put("insights", insights);
        data.put("dataSources", jdbc.queryForList("SELECT source_origin AS sourceOrigin,COUNT(*) AS recordCount,COALESCE(SUM(amount),0) AS amount,MAX(COALESCE(verified_at,created_at)) AS latestAt FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED' GROUP BY source_origin ORDER BY recordCount DESC", enterpriseId));
        data.put("scope", "只读辅助分析：不执行付款、审批、放款或修改业务数据。");
        return data;
    }
    private void add(List<Map<String,Object>> rows, String level, String title, String summary, String action) {
        Map<String,Object> item = new LinkedHashMap<>(); item.put("level", level); item.put("title", title); item.put("summary", summary); item.put("action", action); rows.add(item);
    }
    private int count(String sql, Object... args) { Integer value = jdbc.queryForObject(sql, Integer.class, args); return value == null ? 0 : value; }
    private BigDecimal money(String sql, Object... args) { BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, args); return value == null ? BigDecimal.ZERO : value; }
    private String yuan(BigDecimal value) { return "¥" + value.setScale(2, RoundingMode.HALF_UP).toPlainString(); }
}
