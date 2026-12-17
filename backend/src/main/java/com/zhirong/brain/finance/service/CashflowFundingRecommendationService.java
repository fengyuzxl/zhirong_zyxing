package com.zhirong.brain.finance.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Produces one finance-backed recommendation that is shared by the finance and financing modules.
 * It intentionally reserves cash for the downside forecast and deducts financing already in process.
 */
@Service
public class CashflowFundingRecommendationService {
    private final CashflowForecastService forecasts;
    private final JdbcTemplate jdbc;

    public CashflowFundingRecommendationService(JdbcTemplate jdbc,CashflowForecastService forecasts) {
        this.forecasts=forecasts; this.jdbc = jdbc; }

    public Map<String, Object> calculate(long enterpriseId) {
        BigDecimal openingBalance = scalar("SELECT COALESCE(SUM(opening_balance),0) FROM finance_account WHERE enterprise_id=? AND status='ACTIVE' AND currency='CNY'", enterpriseId);
        BigDecimal confirmedCashFlow = scalar("SELECT COALESCE(SUM(CASE WHEN direction='IN' THEN amount ELSE -amount END),0) FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED' AND transaction_date<=CURDATE() AND currency='CNY'", enterpriseId);
        BigDecimal cashBalance = openingBalance.add(confirmedCashFlow);
        BigDecimal payable = scalar("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='PAYABLE' AND currency='CNY' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        BigDecimal receivable = scalar("SELECT COALESCE(SUM(total_amount-settled_amount),0) FROM receivable_payable WHERE enterprise_id=? AND business_type='RECEIVABLE' AND currency='CNY' AND status NOT IN ('SETTLED','CANCELLED')", enterpriseId);
        Map<String,Object> forecast=forecasts.calculate(enterpriseId);
        BigDecimal averageIncome=number(forecast.get("weightedIncome")),averageExpense=number(forecast.get("weightedExpense"));
        BigDecimal downsideMonthlyNet=BigDecimal.ZERO,projectedBalance=cashBalance,lowestBalance=cashBalance;
        @SuppressWarnings("unchecked") List<Map<String,Object>> forecastRows=(List<Map<String,Object>>)forecast.get("items");
        for(var row:forecastRows)if("FORECAST".equals(row.get("type"))){downsideMonthlyNet=number(row.get("lowNetCashFlow"));projectedBalance=projectedBalance.add(downsideMonthlyNet);lowestBalance=lowestBalance.min(projectedBalance);}
        BigDecimal safetyReserve=averageExpense.max(payable.multiply(new BigDecimal("0.30"))).setScale(2,RoundingMode.HALF_UP);
        BigDecimal grossGap=Boolean.TRUE.equals(forecast.get("sufficient"))?safetyReserve.subtract(lowestBalance).max(BigDecimal.ZERO):BigDecimal.ZERO;
        BigDecimal inProcessAmount = scalar("""
                SELECT COALESCE(SUM(apply_amount),0) FROM financing_application
                WHERE enterprise_id=? AND status IN ('SUBMITTED','SUPPLEMENT','REVIEWING','APPROVED')
                """, enterpriseId);
        BigDecimal recommendedAmount = grossGap.subtract(inProcessAmount).max(BigDecimal.ZERO);
        if (recommendedAmount.signum() > 0) {
            recommendedAmount = recommendedAmount.divide(BigDecimal.valueOf(1000), 0, RoundingMode.CEILING)
                    .multiply(BigDecimal.valueOf(1000));
        }
        List<Map<String, Object>> relatedNeeds = jdbc.queryForList("""
                SELECT id,need_no AS needNo,status,amount FROM financing_need
                WHERE enterprise_id=? AND recommendation_source='CASHFLOW_FORECAST'
                  AND status NOT IN ('CLOSED','WITHDRAWN','REJECTED')
                ORDER BY created_at DESC LIMIT 1
                """, enterpriseId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sufficient",forecast.get("sufficient"));
        result.put("cashBalance", cashBalance);
        result.put("receivable", receivable);
        result.put("payable", payable);
        result.put("averageIncome", averageIncome);
        result.put("averageExpense", averageExpense);
        result.put("downsideMonthlyNet", downsideMonthlyNet);
        result.put("lowestProjectedBalance", lowestBalance);
        result.put("safetyReserve", safetyReserve);
        result.put("grossGap", grossGap);
        result.put("inProcessAmount", inProcessAmount);
        result.put("recommendedAmount", recommendedAmount);
        result.put("recommendedTermMonths", 12);
        result.put("hasFundingGap", recommendedAmount.signum() > 0);
        result.put("relatedNeed", relatedNeeds.isEmpty() ? null : relatedNeeds.get(0));
        result.put("message", !Boolean.TRUE.equals(forecast.get("sufficient"))?"完整月份样本不足，暂不从预测推算融资缺口；请核对台账后按实际用途手工形成需求。":recommendedAmount.signum() > 0
                ? "基于未来三个月保守现金流情景，建议补足现金安全垫并发起融资需求。"
                : "保守现金流预测可覆盖当前安全垫，暂不建议新增融资需求。");
        return result;
    }

    private BigDecimal scalar(String sql, long enterpriseId) {
        BigDecimal value = jdbc.queryForObject(sql, BigDecimal.class, enterpriseId);
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal number(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(value));
    }
}
