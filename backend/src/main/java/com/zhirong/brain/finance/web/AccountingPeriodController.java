package com.zhirong.brain.finance.web;
import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.system.service.AuthService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/finance/periods")
public class AccountingPeriodController {
 private final JdbcTemplate jdbc;private final AuthService auth;
 public AccountingPeriodController(JdbcTemplate jdbc,AuthService auth){this.jdbc=jdbc;this.auth=auth;}
 @PutMapping("/{id}") @Transactional
 public ApiResponse<Void> update(@PathVariable long id,@RequestBody PeriodChange r,@RequestHeader(value="Authorization",required=false)String authorization){
  var s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员");
  if(r.periodYear()<2000||r.periodYear()>2100||r.periodMonth()<1||r.periodMonth()>12||r.startDate()==null||r.endDate()==null||!Set.of("OPEN","CLOSED").contains(String.valueOf(r.status())))throw new IllegalArgumentException("请填写有效年月、日期和期间状态");
  var month=YearMonth.of(r.periodYear(),r.periodMonth());if(!month.atDay(1).equals(r.startDate())||!month.atEndOfMonth().equals(r.endDate()))throw new IllegalArgumentException("会计期间起止日期须覆盖所选自然月");
  var rows=jdbc.queryForList("SELECT period_year AS y,period_month AS m FROM accounting_period WHERE enterprise_id=? AND id=? FOR UPDATE",s.enterpriseId(),id);if(rows.isEmpty())throw new IllegalArgumentException("期间不存在或无权修改");
  Integer used=jdbc.queryForObject("SELECT COUNT(*) FROM voucher WHERE enterprise_id=? AND period_id=?",Integer.class,s.enterpriseId(),id);
  if(used!=null&&used>0&&(((Number)rows.get(0).get("y")).intValue()!=r.periodYear()||((Number)rows.get(0).get("m")).intValue()!=r.periodMonth()))throw new IllegalArgumentException("该期间已有凭证，不能更改年月；可在符合条件时调整开放/结账状态");
  if("CLOSED".equals(r.status())){Integer pending=jdbc.queryForObject("SELECT COUNT(*) FROM voucher WHERE enterprise_id=? AND period_id=? AND status IN ('DRAFT','SUBMITTED')",Integer.class,s.enterpriseId(),id);if(pending!=null&&pending>0)throw new IllegalArgumentException("期间仍有草稿或待审核凭证，请先处理后结账");}
  Integer duplicate=jdbc.queryForObject("SELECT COUNT(*) FROM accounting_period WHERE enterprise_id=? AND period_year=? AND period_month=? AND id<>?",Integer.class,s.enterpriseId(),r.periodYear(),r.periodMonth(),id);if(duplicate!=null&&duplicate>0)throw new IllegalArgumentException("该年月的会计期间已存在");
  jdbc.update("UPDATE accounting_period SET period_year=?,period_month=?,start_date=?,end_date=?,status=?,closed_by=CASE WHEN ?='CLOSED' THEN ? ELSE NULL END,closed_at=CASE WHEN ?='CLOSED' THEN CURRENT_TIMESTAMP(3) ELSE NULL END WHERE id=? AND enterprise_id=?",r.periodYear(),r.periodMonth(),r.startDate(),r.endDate(),r.status(),r.status(),s.userId(),r.status(),id,s.enterpriseId());
  auth.writeAudit(s.enterpriseId(),s.userId(),"FINANCE","UPDATE_PERIOD","accounting_period",String.valueOf(id),"SUCCESS","local","{}");return ApiResponse.ok(null);
 }
 public record PeriodChange(int periodYear,int periodMonth,LocalDate startDate,LocalDate endDate,String status){}
}
