package com.hatch.platform.me;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.platform.security.SecurityConfig;
import com.hatch.platform.workspace.Role;
import com.hatch.platform.workspace.WorkspaceSummary;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(MeController.class)
@Import(SecurityConfig.class)
@MockitoBean(types = MeService.class)
class MeControllerTests {

    private static final SignedInUser DEMO = new SignedInUser("kc-demo", "Demo Owner", "Demo", "demo@hatch.test");

    private final MockMvc mockMvc;
    private final MeService meService;

    MeControllerTests(@Autowired MockMvc mockMvc, @Autowired MeService meService) {
        this.mockMvc = mockMvc;
        this.meService = meService;
    }

    @Test
    void readsWhoIsSignedInFromTheirToken() throws Exception {
        given(meService.findOrRegister(any())).willReturn(demoWithOneWorkspace());
        MockHttpServletRequestBuilder request = get("/api/me").with(jwt().jwt((token) -> token.subject("kc-demo").claim("name", "Demo Owner").claim("given_name", "Demo").claim("email", "demo@hatch.test")));
        mockMvc.perform(request).andExpect(status().isOk());
        verify(meService).findOrRegister(DEMO);
    }

    @Test
    void returnsTheUserWithTheirWorkspaces() throws Exception {
        given(meService.findOrRegister(any())).willReturn(demoWithOneWorkspace());
        ResultActions me = mockMvc.perform(get("/api/me").with(jwt()));
        me.andExpect(jsonPath("$.name").value("Demo Owner")).andExpect(jsonPath("$.workspaces[0].name").value("Demo's workspace")).andExpect(jsonPath("$.workspaces[0].role").value("OWNER"));
    }

    @Test
    void refusesRequestsWithoutAToken() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    private static MeDto demoWithOneWorkspace() {
        WorkspaceSummary workspace = new WorkspaceSummary(UUID.randomUUID(), "Demo's workspace", Role.OWNER);
        return new MeDto(UUID.randomUUID(), "Demo Owner", "demo@hatch.test", List.of(workspace));
    }
}
