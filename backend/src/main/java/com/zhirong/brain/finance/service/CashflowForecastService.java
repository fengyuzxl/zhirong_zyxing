package com.zhirong.brain.finance.service;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.*;
import java.time.*;
import java.util.*;

@Service
public class CashflowForecastService {
 private final JdbcTemplate jdbc;
 public CashflowForecastService(JdbcTemplate jdbc){this.jdbc=jdbc;}
 public Map<String,Object> calculate(long enterpriseId){
  LocalDate today=LocalDate.now();YearMonth current=YearMonth.from(today);
  var rows=jdbc.queryForList("""
   SELECT DATE_FORMAT(transaction_date,'%Y-%m') AS month,COUNT(*) AS recordCount,
    SUM(CASE WHEN direction='IN' THEN amount ELSE 0 END) AS income,
    SUM(CASE WHEN direction='OUT' THEN amount ELSE 0 END) AS expense
   FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED'
     AND transaction_date>=? AND transaction_date<=?
     AND currency='CNY' AND COALESCE(source_type,'') NOT IN ('FINANCING','EQUITY')
   GROUP BY DATE_FORMAT(transaction_date,'%Y-%m') ORDER BY month
   """,enterpriseId,current.minusMonths(6).atDay(1),today);
  var source=jdbc.queryForList("SELECT source_origin AS sourceOrigin,COUNT(*) AS recordCount FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED' AND transaction_date>=? AND transaction_date<=? AND currency='CNY' AND COALESCE(source_type,'') NOT IN ('FINANCING','EQUITY') GROUP BY source_origin",enterpriseId,current.minusMonths(6).atDay(1),today);
  var dues=jdbc.queryForList("SELECT DATE_FORMAT(GREATEST(due_date,?), '%Y-%m') AS month,business_type AS businessType,SUM(total_amount-settled_amount) AS amount FROM receivable_payable WHERE enterprise_id=? AND currency='CNY' AND status NOT IN ('SETTLED','CANCELLED') AND due_date IS NOT NULL AND due_date<=? GROUP BY month,business_type",current.plusMonths(1).atDay(1),enterpriseId,current.plusMonths(3).atEndOfMonth());
  BigDecimal opening=jdbc.queryForObject("SELECT COALESCE(SUM(opening_balance),0) FROM finance_account WHERE enterprise_id=? AND status='ACTIVE' AND currency='CNY'",BigDecimal.class,enterpriseId);
  BigDecimal flow=jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN direction='IN' THEN amount ELSE -amount END),0) FROM cash_transaction WHERE enterprise_id=? AND status='CONFIRMED' AND transaction_date<=? AND currency='CNY'",BigDecimal.class,enterpriseId,today);
  Map<String,Object> result=project(rows,dues,current,number(opening).add(number(flow)));
  long scenarioCount=source.stream().filter(x->List.of("SIMULATED_SCENARIO","DEMO_SEED").contains(String.valueOf(x.get("sourceOrigin")))).mapToLong(x->((Number)x.get("recordCount")).longValue()).sum();
  if(scenarioCount>0)result.put("notice",result.get("notice")+" 当前分析含 "+scenarioCount+" 笔生成案例流水，属于混合账套情景分析，不代表真实企业经营预测。");
  result.put("dataSources",source);result.put("asOf",today);return result;
 }
 public static Map<String,Object> project(List<Map<String,Object>> rows,List<Map<String,Object>> dues,YearMonth current,BigDecimal opening){
  Map<String,Map<String,Object>> byMonth=new HashMap<>();for(var r:rows)byMonth.put(String.valueOf(r.get("month")),r);
  List<Map<String,Object>> items=new ArrayList<>(),samples=new ArrayList<>();int missing=0;
  for(int i=-6;i<=0;i++){
   String month=current.plusMonths(i).toString();var raw=byMonth.get(month);var r=new LinkedHashMap<String,Object>();
   r.put("month",month);r.put("income",round(raw==null?0:raw.get("income")));r.put("expense",round(raw==null?0:raw.get("expense")));
   r.put("netCashFlow",number(r.get("income")).subtract(number(r.get("expense"))));r.put("type","HISTORY");r.put("partial",i==0);r.put("missing",raw==null);
   items.add(r);if(i<0){if(raw==null)missing++;else samples.add(r);}
  }
  double baseIn=median(samples.stream().skip(Math.max(0,samples.size()-3)).mapToDouble(r->number(r.get("income")).doubleValue()).toArray());
  double baseOut=median(samples.stream().skip(Math.max(0,samples.size()-3)).mapToDouble(r->number(r.get("expense")).doubleValue()).toArray());
  double trendIn=trend(samples,"income",baseIn),trendOut=trend(samples,"expense",baseOut);
  double average=samples.stream().mapToDouble(r->number(r.get("netCashFlow")).doubleValue()).average().orElse(0);
  double mad=median(samples.stream().mapToDouble(r->Math.abs(number(r.get("netCashFlow")).doubleValue()-average)).toArray());
  double uncertainty=Math.max(mad,Math.max(baseOut*.15,baseIn*.15));
  BigDecimal balance=opening;double damp=0;
  if(samples.size()>=3)for(int i=1;i<=3;i++){
   String month=current.plusMonths(i).toString();damp+=Math.pow(.5,i);
   double scheduledPayable=dues.stream().filter(r->month.equals(r.get("month"))&&"PAYABLE".equals(r.get("businessType"))).mapToDouble(r->number(r.get("amount")).doubleValue()).sum();
   double scheduledReceivable=dues.stream().filter(r->month.equals(r.get("month"))&&"RECEIVABLE".equals(r.get("businessType"))).mapToDouble(r->number(r.get("amount")).doubleValue()).sum();
   BigDecimal income=round(Math.max(0,baseIn+trendIn*damp));BigDecimal expense=round(Math.max(scheduledPayable,Math.max(0,baseOut+trendOut*damp)));
   BigDecimal net=income.subtract(expense),width=round(uncertainty*Math.sqrt(i)*(1+missing*.15));balance=balance.add(net);
   Map<String,Object> row=new LinkedHashMap<>();row.put("month",month);row.put("type","FORECAST");row.put("income",income);row.put("expense",expense);row.put("netCashFlow",net);row.put("estimatedBalance",balance);row.put("lowNetCashFlow",net.subtract(width));row.put("highNetCashFlow",net.add(width));row.put("confidenceRange",width);row.put("scheduledPayable",round(scheduledPayable));row.put("scheduledReceivable",round(scheduledReceivable));items.add(row);
  }
  Map<String,Object> result=new LinkedHashMap<>();result.put("method","完整月份稳健中位数 + 封顶阻尼趋势 + 已知应付支出约束 + 扩展情景区间（非统计置信保证）");result.put("items",items);result.put("sampleMonths",samples.size());result.put("missingMonths",missing);result.put("sufficient",samples.size()>=3);result.put("weightedIncome",round(baseIn));result.put("weightedExpense",round(baseOut));result.put("incomeTrend",round(trendIn));result.put("expenseTrend",round(trendOut));result.put("averageNetCashFlow",round(average));result.put("volatility",round(mad));result.put("openingBalance",opening);
  result.put("notice",samples.size()<3?"不足三个有记录的完整月份，暂不生成预测。请补齐历史；无记录不等于企业真实零收支。":"仅人民币口径；本月未完结数据不参与拟合；剔除融资与股权一次性收入，不使用人为季节系数。应付到期额作为支出下限，应收仅展示、不自动视为已收现金。区间是情景范围，不是保证。"+(missing>0?" 部分月份缺记录，预测不确定性已放大。":""));
  return result;
 }
 private static double median(double[] data){if(data.length==0)return 0;Arrays.sort(data);int n=data.length;return n%2==0?(data[n/2-1]+data[n/2])/2:data[n/2];}
 private static double trend(List<Map<String,Object>> rows,String key,double level){if(rows.size()<2)return 0;double[] changes=new double[rows.size()-1];for(int i=1;i<rows.size();i++){long gap=java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.parse(String.valueOf(rows.get(i-1).get("month"))),YearMonth.parse(String.valueOf(rows.get(i).get("month"))));changes[i-1]=(number(rows.get(i).get(key)).doubleValue()-number(rows.get(i-1).get(key)).doubleValue())/Math.max(1,gap);}return Math.max(-level*.1,Math.min(level*.1,median(changes)));}
 private static BigDecimal number(Object o){return o==null?BigDecimal.ZERO:new BigDecimal(String.valueOf(o));}
 private static BigDecimal round(Object o){return number(o).setScale(2,RoundingMode.HALF_UP);}
}
