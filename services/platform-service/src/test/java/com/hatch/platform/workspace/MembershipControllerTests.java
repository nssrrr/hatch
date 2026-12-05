package com.hatch.platform.workspace;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.platform.security.SecurityConfig;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(MembershipController.class)
@Import(SecurityConfig.class)
@MockitoBean(types = MembershipService.class)
class MembershipControllerTests {

    private static final UUID WORKSPACE = UUID.randomUUID();

    private final MockMvc mockMvc;
    private final MembershipService memberships;

    MembershipControllerTests(@Autowired MockMvc mockMvc, @Autowired MembershipService memberships) {
        this.mockMvc = mockMvc;
        this.memberships = memberships;
    }

    @Test
    void answersWithTheRoleForAMember() throws Exception {
        given(memberships.roleOf("kc-demo", WORKSPACE)).willReturn(Optional.of(Role.OWNER));
        mockMvc.perform(askAs("kc-demo")).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    void answers404ForSomeoneWhoIsNotAMember() throws Exception {
        given(memberships.roleOf("kc-stranger", WORKSPACE)).willReturn(Optional.empty());
        mockMvc.perform(askAs("kc-stranger")).andExpect(status().isNotFound());
    }

    @Test
    void refusesRequestsWithoutAToken() throws Exception {
        mockMvc.perform(get("/internal/memberships").param("workspace", WORKSPACE.toString())).andExpect(status().isUnauthorized());
    }

    private static MockHttpServletRequestBuilder askAs(String keycloakId) {
        MockHttpServletRequestBuilder request = get("/internal/memberships").param("workspace", WORKSPACE.toString());
        return request.with(jwt().jwt((token) -> token.subject(keycloakId)));
    }
}
