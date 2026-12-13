package com.approval.audit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 审计类别归并规则：认证安全事件必须落 AUTH。 */
class AuditServiceCategoryTest {

    @Test
    void loginAndSessionEventsAreAuth() {
        assertThat(AuditService.categoryOf("LOGIN")).isEqualTo("AUTH");
        assertThat(AuditService.categoryOf("LOGIN_CAPTCHA")).isEqualTo("AUTH");
        assertThat(AuditService.categoryOf("LOGOUT")).isEqualTo("AUTH");
        assertThat(AuditService.categoryOf("SESSION_KICKED")).isEqualTo("AUTH");
        assertThat(AuditService.categoryOf("PASSWORD_CHANGED")).isEqualTo("AUTH");
    }

    @Test
    void businessEventsAreOper() {
        assertThat(AuditService.categoryOf("USER_CREATED")).isEqualTo("OPER");
        assertThat(AuditService.categoryOf("ROLE_UPDATED")).isEqualTo("OPER");
        assertThat(AuditService.categoryOf("ORDER_APPROVED")).isEqualTo("OPER");
        assertThat(AuditService.categoryOf(null)).isEqualTo("OPER");
    }
}
