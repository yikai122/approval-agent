package com.approval.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordChangeGateFilterTest {

    private final PasswordChangeGateFilter filter = new PasswordChangeGateFilter();

    @Test
    void blocksBusinessRequestsUntilPasswordChanged() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/users");
        request.getSession(true).setAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED, true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void allowsPasswordChangeRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/auth/password");
        request.getSession(true).setAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED, true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
