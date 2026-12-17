package com.zhirong.brain.flow;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import com.zhirong.brain.finance.service.CashflowForecastService;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest
class DataEnrichmentTest {
 @Autowired JdbcTemplate jdbc;
 @Autowired CashflowForecastService forecasts;
 long count(String sql){return jdbc.queryForObject(sql,Long.class);}
 @Test void publicDataHasSourcesAndDoesNotEnterEnterpriseCash(){
  assertEquals(11,count("SELECT COUNT(*) FROM public_reference_data WHERE source_url LIKE 'https://%' AND published_on IS NOT NULL"));
  assertEquals(0,count("SELECT COUNT(*) FROM cash_transaction WHERE source_origin='PUBLIC_REFERENCE'"));
  assertEquals(0,jdbc.queryForObject("SELECT metric_value FROM public_reference_data WHERE reference_code='IND_MARGIN'",java.math.BigDecimal.class).compareTo(new java.math.BigDecimal("5.31")));
 }
 @Test void completeScenarioBatchRetainsTruthfulProvenance(){
  assertEquals(28,count("SELECT COUNT(*) FROM cash_transaction WHERE enterprise_id=1 AND transaction_no LIKE 'BIZ27-%' AND source_origin='SIMULATED_SCENARIO'"));
  assertEquals(16,count("SELECT COUNT(*) FROM receivable_payable WHERE enterprise_id=1 AND business_no LIKE 'BIZ27-%' AND source_type='SIMULATED_SCENARIO'"));
  assertEquals(12,count("SELECT COUNT(*) FROM voucher WHERE enterprise_id=1 AND voucher_no LIKE 'BIZ27-%' AND status='DRAFT' AND source_origin='SIMULATED_SCENARIO'"));
  assertEquals(10,count("SELECT COUNT(*) FROM peer_loan WHERE enterprise_id=1 AND loan_no LIKE 'BIZ27-%' AND status IN ('REQUESTED','REJECTED') AND source_origin='SIMULATED_SCENARIO'"));
  assertEquals(0,count("SELECT COUNT(*) FROM voucher v LEFT JOIN (SELECT voucher_id,SUM(debit_amount) d,SUM(credit_amount) c,COUNT(*) n FROM voucher_entry GROUP BY voucher_id) e ON e.voucher_id=v.id WHERE v.voucher_no LIKE 'BIZ27-%' AND (e.n IS NULL OR e.n<>2 OR e.d<>v.total_debit OR e.c<>v.total_credit)"));
 }
 @Test void expandedHistoryIsCompleteAndForecastDisclosesScenario(){
  var f=forecasts.calculate(1);assertEquals(6,((Number)f.get("sampleMonths")).intValue());assertEquals(true,f.get("sufficient"));assertTrue(String.valueOf(f.get("notice")).contains("案例"));
 }
}
