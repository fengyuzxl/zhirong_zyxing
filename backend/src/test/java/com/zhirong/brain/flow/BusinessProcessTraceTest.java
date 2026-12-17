package com.zhirong.brain.flow;

import com.zhirong.brain.system.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BusinessProcessTraceTest {
    final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    final AuthService auth=mock(AuthService.class);
    final BusinessProcessTraceController controller=new BusinessProcessTraceController(jdbc,auth);
    AuthService.LoginSession login(boolean admin) {
        var s=new AuthService.LoginSession("test",7,42,"user","经办人","企业",List.of(admin?"企业管理员":"普通用户"),List.of(),LocalDateTime.now());
        when(auth.requireSession("Bearer test")).thenReturn(s);return s;
    }
    @Test void unauthenticatedCannotReadAnyTrace(){
        when(auth.requireSession(null)).thenThrow(new IllegalArgumentException("请登录"));
        assertThrows(IllegalArgumentException.class,()->controller.payment(10,null));verifyNoInteractions(jdbc);
    }
    @Test void missingOrUnauthorizedPaymentCannotReadDependentEvidence(){
        login(false);
        assertThrows(IllegalArgumentException.class,()->controller.payment(10,"Bearer test"));
        verify(jdbc).queryForList(contains("AND o.created_by=?"),eq(42L),eq(10L),eq(7L));
        verifyNoMoreInteractions(jdbc);
    }
    @Test void paymentEvidenceRemainsScopedToSelectedOrder(){
        login(false);
        when(jdbc.queryForList(contains("FROM payment_order o"),eq(42L),eq(10L),eq(7L))).thenReturn(List.of(Map.of("id",10L,"payableId",3L,"orderNo","PAY-10")));
        var result=controller.payment(10,"Bearer test");assertTrue(result.success());
        verify(jdbc).queryForList(contains("FROM payment_risk_event"),eq(42L),eq(10L));
        verify(jdbc).queryForList(contains("st.order_no=?"),eq(42L),eq(42L),eq(10L),eq(42L),eq("PAY-10"));
    }
    @Test void financingOutsideEnterpriseCannotReadLedger(){
        login(false);
        assertThrows(IllegalArgumentException.class,()->controller.financing(10,"Bearer test"));
        verify(jdbc).queryForList(contains("FROM financing_application WHERE enterprise_id=? AND id=?"),eq(42L),eq(10L));verifyNoMoreInteractions(jdbc);
    }
    @Test void equityShowsOnlyCurrentInvestorInSelectedEvent(){
        login(false);when(jdbc.queryForList(contains("FROM equity_financing_event WHERE"),eq(42L),eq(10L))).thenReturn(List.of(Map.of("id",10L)));
        assertTrue(controller.equity(10,"Bearer test").success());
        verify(jdbc).queryForList(contains("i.investor_user_id=? ORDER BY i.id"),eq(42L),eq(10L),eq(7L));
    }
    @Test void ordinaryUserCannotResolveDifference(){
        var s=login(false);doThrow(new IllegalArgumentException("无权限")).when(auth).requireAnyRole(s,"企业管理员");
        assertThrows(IllegalArgumentException.class,()->controller.resolveDifference(10,20,"Bearer test",new BusinessProcessTraceController.DifferenceResolution("回单1","核实金额差异")));verifyNoInteractions(jdbc);
    }
    @Test void resolutionCannotChangeUnrelatedOrAlreadyHandledDifference(){
        login(true);when(jdbc.update(anyString(),any(Object[].class))).thenReturn(0);
        assertThrows(IllegalArgumentException.class,()->controller.resolveDifference(10,20,"Bearer test",new BusinessProcessTraceController.DifferenceResolution("回单1","核实金额差异")));
        verify(jdbc).update(contains("st.order_no=o.order_no"),eq(10L),eq(7L),contains("核验依据：回单1"),eq(42L),eq(42L),eq(42L),eq(20L));
    }
    @Test void manualResolutionPreservesEvidenceAndOriginalDifferenceType(){
        login(true);when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        assertTrue(controller.resolveDifference(10,20,"Bearer test",new BusinessProcessTraceController.DifferenceResolution("回单1","银行手续费已核实")).success());
        verify(jdbc).update(contains("d.handle_comment=?"),eq(10L),eq(7L),contains("银行手续费已核实"),eq(42L),eq(42L),eq(42L),eq(20L));
        verify(auth).writeAudit(eq(42L),eq(7L),eq("FLOW"),eq("RESOLVE_RECONCILIATION_DIFFERENCE"),eq("reconciliation_detail"),eq("20"),eq("SUCCESS"),eq("workflow"),eq("{}"));
    }
}
