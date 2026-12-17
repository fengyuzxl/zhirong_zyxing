package com.zhirong.brain.finance.service;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class CashflowForecastTest {
 final YearMonth current=YearMonth.of(2026,10);
 Map<String,Object> row(String m,double in,double out){return Map.of("month",m,"income",in,"expense",out);}
 @SuppressWarnings("unchecked") List<Map<String,Object>> forecasts(Map<String,Object> result){return ((List<Map<String,Object>>)result.get("items")).stream().filter(x->"FORECAST".equals(x.get("type"))).toList();}
 @Test void insufficientCompleteMonthsNeverInventForecast(){var r=CashflowForecastService.project(List.of(row("2026-09",100,80),row("2026-10",1000000,0)),List.of(),current,BigDecimal.ZERO);assertFalse((Boolean)r.get("sufficient"));assertTrue(forecasts(r).isEmpty());}
 @Test void partialMonthDoesNotLeakIntoTrend(){var a=List.of(row("2026-07",100,80),row("2026-08",100,80),row("2026-09",100,80));var b=new ArrayList<>(a);b.add(row("2026-10",10000000,1));assertEquals(forecasts(CashflowForecastService.project(a,List.of(),current,BigDecimal.ZERO)),forecasts(CashflowForecastService.project(b,List.of(),current,BigDecimal.ZERO)));}
 @Test void flatHistoryDoesNotGrowByInventedSeasonality(){var rows=List.of(row("2026-07",100,80),row("2026-08",100,80),row("2026-09",100,80));for(var r:forecasts(CashflowForecastService.project(rows,List.of(),current,BigDecimal.ZERO)))assertEquals(new BigDecimal("100.00"),r.get("income"));}
 @Test void fallingHistoryCanProduceNegativeNetAndCashBalance(){var rows=List.of(row("2026-07",110,150),row("2026-08",100,160),row("2026-09",80,170));var r=forecasts(CashflowForecastService.project(rows,List.of(),current,BigDecimal.ZERO));assertTrue(((BigDecimal)r.get(0).get("netCashFlow")).signum()<0);assertTrue(((BigDecimal)r.get(2).get("estimatedBalance")).signum()<0);}
 @Test void knownPayablesConstrainExpenseWithoutAddingReceivablesAsCash(){var rows=List.of(row("2026-07",100,80),row("2026-08",100,80),row("2026-09",100,80));var due=List.of(Map.<String,Object>of("month","2026-11","businessType","PAYABLE","amount",300),Map.<String,Object>of("month","2026-11","businessType","RECEIVABLE","amount",9000));var f=forecasts(CashflowForecastService.project(rows,due,current,BigDecimal.ZERO));assertEquals(new BigDecimal("300.00"),f.get(0).get("expense"));assertEquals(new BigDecimal("100.00"),f.get(0).get("income"));}
 @Test void distantScenarioWidthExpandsAndTrendIsCapped(){var rows=List.of(row("2026-07",1,10),row("2026-08",1,10),row("2026-09",10000,10));var result=CashflowForecastService.project(rows,List.of(),current,BigDecimal.ZERO);assertTrue(((BigDecimal)result.get("incomeTrend")).doubleValue()<=500.1);var f=forecasts(result);assertTrue(((BigDecimal)f.get(2).get("confidenceRange")).compareTo((BigDecimal)f.get(0).get("confidenceRange"))>0);}
}
