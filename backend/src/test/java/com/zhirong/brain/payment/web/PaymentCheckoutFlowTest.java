package com.zhirong.brain.payment.web;
import com.zhirong.brain.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PaymentCheckoutFlowTest {
 final JdbcTemplate jdbc=mock(JdbcTemplate.class);
 final AuthService auth=mock(AuthService.class);
 final PaymentController controller=new PaymentController(jdbc,auth,null,null,null);
 final HttpServletRequest request=mock(HttpServletRequest.class);
 void setup(long owner){
  when(auth.requireSession("Bearer test")).thenReturn(new AuthService.LoginSession("test",7,42,"user","用户","企业",List.of("普通用户"),List.of(),LocalDateTime.now()));
  var order=new HashMap<String,Object>();order.put("id",10L);order.put("orderNo","PAY-10");order.put("amount",100);order.put("currency","CNY");order.put("settlementAmount",100);order.put("settlementCurrency","CNY");order.put("status","PAYING");order.put("createdBy",owner);order.put("methodCode","BANK");order.put("methodName","模拟银行");order.put("methodId",1);order.put("channelId",1);
  when(jdbc.queryForMap(contains("FOR UPDATE"),eq(10L),eq(42L))).thenReturn(order);
 }
 @Test void resumesUnexpiredCheckoutWithoutCreatingNewPayment(){
  setup(7);when(jdbc.queryForList(contains("FROM payment_checkout"),eq(42L),eq(10L))).thenReturn(List.of(Map.of("id",99L,"checkoutNo","CK-99","expiresMinutes",4)));
  var result=controller.checkout(10,"Bearer test",request);assertEquals(99L,result.data().get("id"));
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void expiredSessionCanBeReplacedOnlyWithoutAnyPendingOrSuccessfulTransaction(){
  setup(7);when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payment_transaction"),eq(Integer.class),eq(42L),eq(10L))).thenReturn(0);
  when(jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class)).thenReturn(100L);
  assertEquals(100L,controller.checkout(10,"Bearer test",request).data().get("id"));
  verify(jdbc).update(contains("SET state='EXPIRED'"),eq(42L),eq(10L));
  verify(jdbc).update(contains("INSERT INTO payment_checkout"),any(Object[].class));
 }
 @Test void receivedCallbackPreventsRenewingCheckoutAndDuplicatePayment(){
  setup(7);when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payment_transaction"),eq(Integer.class),eq(42L),eq(10L))).thenReturn(1);
  assertThrows(IllegalArgumentException.class,()->controller.checkout(10,"Bearer test",request));
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void anotherUserCannotResumeAnOrderCheckout(){
  setup(8);assertThrows(IllegalArgumentException.class,()->controller.checkout(10,"Bearer test",request));
  verify(jdbc,never()).queryForList(anyString(),any(Object[].class));
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void unresolvedRiskBlocksCheckoutEvenIfClientBypassesWizard(){
  setup(7);when(jdbc.queryForObject(contains("FROM payment_risk_event"),eq(Integer.class),eq(42L),eq(10L))).thenReturn(1);
  assertThrows(IllegalArgumentException.class,()->controller.checkout(10,"Bearer test",request));
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
}
