package com.zhirong.brain.flow;
import com.zhirong.brain.system.service.AuthService;
import com.zhirong.brain.payment.web.PaymentController;
import com.zhirong.brain.financing.web.FinancingController;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.mock.web.MockHttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class WorkflowIntegrationTest {
 @Autowired com.zhirong.brain.finance.service.CashflowForecastService forecasts;
 @Autowired com.zhirong.brain.finance.web.DataInventoryController inventory;
 @Autowired com.zhirong.brain.finance.web.FinanceController finance;
 @Autowired com.zhirong.brain.finance.web.AccountingPeriodController periods;
 @Autowired JdbcTemplate jdbc;
 @Autowired AuthService auth;
 @Autowired PaymentController payment;
 @Autowired FinancingController financing;
 @Autowired BusinessProcessTraceController trace;
 String token;long partner;
 final MockHttpServletRequest request=new MockHttpServletRequest();
 @BeforeEach void prepare(){
  token="Bearer "+auth.login("admin","Admin@123","workflow-test").get("token");
  jdbc.update("INSERT INTO business_partner(enterprise_id,partner_code,partner_name,partner_type,status) VALUES(1,?, '回滚测试单位','BOTH','ACTIVE')","TEST-"+UUID.randomUUID().toString().substring(0,12));partner=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
 }
 long obligation(String type){jdbc.update("INSERT INTO receivable_payable(enterprise_id,business_no,business_type,partner_id,occurrence_date,due_date,total_amount,settled_amount,currency,status,created_by) VALUES(1,?,?,?,CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),100000,0,'CNY','OPEN',1)","TEST-"+UUID.randomUUID().toString().substring(0,12),type,partner);return jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);}
 @Test void paymentTraversesCreationCheckoutReviewAndTrace(){
  long payable=obligation("PAYABLE");
  var result=payment.createOrder(token,new PaymentController.OrderRequest(partner,new BigDecimal("1000"),"回滚测试付款",null,"CNY",payable,null),request);
  long id=((Number)result.data().get("id")).longValue();
  jdbc.update("UPDATE payment_risk_event SET status='CONFIRMED',disposition='RELEASE' WHERE order_id=?",id);
  payment.submit(id,token,request);long checkout=((Number)payment.checkout(id,token,request).data().get("id")).longValue();
  payment.confirmCheckout(checkout,token,request);payment.reviewPayment(id,"approve",token,request);
  assertFalse(((List<?>)trace.payment(id,token).data().get("cash")).isEmpty());
  assertEquals("PARTIAL",jdbc.queryForObject("SELECT status FROM receivable_payable WHERE id=?",String.class,payable));
 }
 @Test void receivableFinancingTraversesEvaluationApplicationAndDisbursement(){
  long source=obligation("RECEIVABLE");long need=((Number)financing.createReceivableFinancingNeed(source,token).data().get("id")).longValue();
  approveAndDisburse(need);
  assertEquals(source, jdbc.queryForObject("SELECT source_business_id FROM financing_need WHERE id=?", Long.class, need));
  assertEquals(0, BigDecimal.ZERO.compareTo(jdbc.queryForObject("SELECT settled_amount FROM receivable_payable WHERE id=?", BigDecimal.class, source)));
 }
 @Test void cashflowFinancingManualNeedTraversesSubmissionApprovalAndDisbursement(){
  var request = new FinancingController.NeedRequest(
      new BigDecimal("100000"), 12, "回滚测试现金周转", "经营现金流",
      "信用担保", new BigDecimal("0.08"), "NORMAL", LocalDate.now().plusDays(30));
  long need = ((Number)financing.createNeed(token, request).data().get("id")).longValue();
  assertTrue(financing.submitNeed(need, token).success());
  approveAndDisburse(need);
 }
 private void approveAndDisburse(long need){
  jdbc.update("INSERT INTO financing_product(product_code,product_name,institution_name,product_type,min_amount,max_amount,min_term_months,max_term_months,annual_rate,fee_rate,guarantee_fee_rate,repayment_method,status) VALUES(?, '回滚测试产品','测试机构','LOAN',1,2000000,1,36,0.02,0,0,'等额本息','ACTIVE')","TEST-"+UUID.randomUUID().toString().substring(0,12));long product=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
  financing.evaluate(need,token);long app=((Number)financing.createApplication(token,new FinancingController.ApplicationRequest(need,product)).data().get("id")).longValue();
  financing.advance(app,"approve","回滚测试：审批通过",token);
  assertEquals("APPROVED", jdbc.queryForObject("SELECT status FROM financing_application WHERE id=?", String.class, app));
  assertTrue(((List<?>)trace.financing(app, token).data().get("cash")).isEmpty());
  financing.advance(app,"disburse","回滚测试：确认到账",token);
  assertFalse(((List<?>)trace.financing(app,token).data().get("cash")).isEmpty());
 }
 @Test void equitySubscriptionDebitsVirtualBalanceAndCreatesLinkedCash(){
  jdbc.update("""
      INSERT INTO financing_participant(enterprise_id,user_id,identity_type,virtual_fund,credit_score,status)
      VALUES(1,1,'INVESTOR',20000,80,'ACTIVE')
      ON DUPLICATE KEY UPDATE virtual_fund=20000,status='ACTIVE'
      """);
  LocalDate today = LocalDate.now();
  var request = new FinancingController.EquityEventRequest(
      "回滚测试募集", new BigDecimal("100000"), BigDecimal.TEN, new BigDecimal("900000"),
      new BigDecimal("1000"), today.minusDays(1), today.plusDays(30), "测试用途");
  long event = ((Number)financing.createEquityEvent(token, request).data().get("id")).longValue();
  var subscription = financing.invest(event, token, new FinancingController.InvestmentRequest(new BigDecimal("10000")));
  long investment = ((Number)subscription.data().get("investmentId")).longValue();
  assertEquals(0, new BigDecimal("10000").compareTo(jdbc.queryForObject(
      "SELECT virtual_fund FROM financing_participant WHERE enterprise_id=1 AND user_id=1 AND identity_type='INVESTOR'", BigDecimal.class)));
  assertEquals(0, new BigDecimal("10000").compareTo(jdbc.queryForObject(
      "SELECT raised_amount FROM equity_financing_event WHERE id=?", BigDecimal.class, event)));
  assertEquals("CONFIRMED", jdbc.queryForObject("SELECT status FROM equity_investment WHERE id=?", String.class, investment));
  assertFalse(((List<?>)trace.equity(event, token).data().get("cash")).isEmpty());
 }
 @Test void paymentFundingNeedIsCreatedWithCorrectParameterCount(){
  long source=obligation("PAYABLE");long order=((Number)payment.createOrder(token,new PaymentController.OrderRequest(partner,new BigDecimal("1000"),"回滚测试资金保障",null,"CNY",source,null),request).data().get("id")).longValue();
  assertTrue(financing.createPaymentFundingNeed(order,token).success());
 }
 @Test void realDatabaseForecastAndInventoryQueriesAreValid(){assertNotNull(forecasts.calculate(1).get("items"));assertTrue(inventory.inventory(token).success());}
 @Test void allFourMasterCategoriesCanBeUpdated(){
  for(String kind:List.of("ACCOUNT","PARTNER","SUBJECT")){
   String type=kind.equals("ACCOUNT")?"BANK":kind.equals("PARTNER")?"BOTH":"ASSET";
   var body=Map.<String,Object>of("code","T"+UUID.randomUUID().toString().substring(0,12),"name","回滚测试资料","type",type,"balanceDirection","DEBIT","openingBalance",0);
   long id=((Number)finance.createMasterData(kind,body,token).data().get("id")).longValue();
   assertTrue(finance.updateMasterData(kind,id,Map.of("name","已修改测试资料","type",type,"balanceDirection","DEBIT","openingBalance",0),token).success());
  }
  jdbc.update("INSERT INTO accounting_period(enterprise_id,period_year,period_month,start_date,end_date,status) VALUES(1,2099,12,'2099-12-01','2099-12-31','OPEN')");long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
  assertTrue(periods.update(id,new com.zhirong.brain.finance.web.AccountingPeriodController.PeriodChange(2099,12,LocalDate.of(2099,12,1),LocalDate.of(2099,12,31),"CLOSED"),token).success());
 }
}

