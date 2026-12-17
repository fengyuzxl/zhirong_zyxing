package com.zhirong.brain.financing.web;

import com.zhirong.brain.system.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ApplicationProgressTest {
  private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
  private final AuthService auth=mock(AuthService.class);
  private final FinancingController controller=new FinancingController(jdbc,auth,null,null,null);
  private void login(){when(auth.requireSession("Bearer test")).thenReturn(new AuthService.LoginSession("test",7,42,"user","用户","企业",List.of("普通用户"),List.of(),LocalDateTime.now()));}
  @Test void rejectsOtherEnterpriseBeforeReadingProgress(){
    login();when(jdbc.queryForObject(anyString(),eq(Integer.class),eq(10L),eq(42L))).thenReturn(0);
    assertThrows(IllegalArgumentException.class,()->controller.applicationProgress(10,"Bearer test"));
    verify(jdbc,never()).queryForList(anyString(),any(Object[].class));
  }
  @Test void readsProgressOnlyForAuthorizedEnterprise(){
    login();when(jdbc.queryForObject(anyString(),eq(Integer.class),eq(10L),eq(42L))).thenReturn(1);
    when(jdbc.queryForList(anyString(),eq(42L),eq(10L))).thenReturn(List.of(Map.of("id",1,"toStatus","SUBMITTED")));
    assertNotNull(controller.applicationProgress(10,"Bearer test"));
    verify(jdbc).queryForList(contains("a.enterprise_id=? AND a.id=?"),eq(42L),eq(10L));
  }
  @Test void requiresAuthentication(){
    when(auth.requireSession(null)).thenThrow(new IllegalArgumentException("请登录"));
    assertThrows(IllegalArgumentException.class,()->controller.applicationProgress(10,null));
    verifyNoInteractions(jdbc);
  }
}
