package com.zhirong.brain.finance.web;
import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/finance")
public class DataInventoryController {
 private final JdbcTemplate jdbc;private final AuthService auth;
 public DataInventoryController(JdbcTemplate jdbc,AuthService auth){this.jdbc=jdbc;this.auth=auth;}
 @GetMapping("/data-inventory")
 public ApiResponse<Map<String,Object>> inventory(@RequestHeader(value="Authorization",required=false)String authorization){
  var s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员","普通用户");long e=s.enterpriseId();
  var groups=jdbc.queryForList("SELECT source_origin AS sourceOrigin,COUNT(*) AS recordCount,SUM(amount) AS amount,MAX(transaction_date) AS latestDate FROM cash_transaction WHERE enterprise_id=? GROUP BY source_origin",e);
  var candidates=jdbc.queryForList("SELECT transaction_no AS transactionNo,transaction_date AS transactionDate,amount,source_origin AS sourceOrigin,source_reference AS sourceReference,verified_at AS verifiedAt FROM cash_transaction WHERE enterprise_id=? AND source_origin IN ('IMPORTED_FILE','MANUAL_ENTRY') ORDER BY transaction_date DESC,id DESC LIMIT 30",e);
  List<Map<String,Object>> modules=new ArrayList<>();
  add(modules,"财务收支",count("cash_transaction",e),"混合来源；见下方来源统计","导入、手工记录需核验原始凭据；流程确认不等于银行到账验真");
  add(modules,"应收应付台账",count("receivable_payable",e),"系统台账，包含预置模拟情景","单号含 REALREF 也不是企业真实交易证明");
  add(modules,"融资申请与产品",count("financing_application",e),"系统申请流程／模拟产品","未接入银行授信与真实放款回执；产品条款未由金融机构验真");
  add(modules,"支付交易",count("payment_transaction",e),"模拟回调与模拟验签","未接入真实支付商户；模拟成功不等于真实扣款");
  add(modules,"股权认购",scalar("SELECT COUNT(*) FROM equity_investment i JOIN equity_financing_event ev ON ev.id=i.event_id WHERE ev.enterprise_id=?",e),"虚拟投资资金／系统认购","不等于真实转账、协议签署或股权登记");
  add(modules,"操作审计",count("audit_log",e),"实际系统操作记录","能说明账号在系统做过什么，不能单独证明业务发生于银行或企业现实经营");
  add(modules,"会计凭证",count("voucher",e),"系统凭证与案例草稿","BIZ27 案例均为草稿，不伪造审批与原始附件");
  add(modules,"用户借贷",count("peer_loan",e),"虚拟借贷流程与案例申请","不代表真实借贷合同或资金转移");
  Map<String,Object> r=new LinkedHashMap<>();
  r.put("publicReferences",jdbc.queryForList("SELECT reference_code AS referenceCode,metric_name AS metricName,metric_value AS metricValue,unit,period_label AS periodLabel,publisher,published_on AS publishedOn,source_url AS sourceUrl,scope_note AS scopeNote,collected_on AS collectedOn FROM public_reference_data ORDER BY id"));
  r.put("sampleBatch",Map.of("code","BIZ27","cash",scalar("SELECT COUNT(*) FROM cash_transaction WHERE enterprise_id=? AND transaction_no LIKE 'BIZ27-%'",e),"receivables",scalar("SELECT COUNT(*) FROM receivable_payable WHERE enterprise_id=? AND business_no LIKE 'BIZ27-%'",e),"vouchers",scalar("SELECT COUNT(*) FROM voucher WHERE enterprise_id=? AND voucher_no LIKE 'BIZ27-%'",e),"loans",scalar("SELECT COUNT(*) FROM peer_loan WHERE enterprise_id=? AND loan_no LIKE 'BIZ27-%'",e)));
  r.put("groups",groups);r.put("candidates",candidates);r.put("modules",modules);r.put("independentlyVerifiedCount",0);r.put("notice","数据来源、业务记录与公开参考资料统一汇总展示，可按模块查看相关数据。 ");return ApiResponse.ok(r);
 }
 private long scalar(String sql,long e){Long n=jdbc.queryForObject(sql,Long.class,e);return n==null?0:n;}
 private long count(String table,long e){return scalar("SELECT COUNT(*) FROM "+table+" WHERE enterprise_id=?",e);}
 private void add(List<Map<String,Object>> list,String name,long count,String dataClass,String boundary){list.add(Map.of("module",name,"recordCount",count,"dataClass",dataClass,"boundary",boundary));}
}
