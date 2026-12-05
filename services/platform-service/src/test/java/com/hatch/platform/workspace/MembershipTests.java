package com.hatch.platform.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.me.MeDto;
import com.hatch.platform.me.MeService;
import com.hatch.platform.me.SignedInUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class MembershipTests {

    private static final SignedInUser DEMO = new SignedInUser("kc-demo", "Demo Owner", "Demo", "demo@hatch.test");
    private static final SignedInUser OTHER = new SignedInUser("kc-other", "Other Person", "Other", "other@hatch.test");

    private final MeService meService;
    private final MembershipService memberships;

    MembershipTests(@Autowired MeService meService, @Autowired MembershipService memberships) {
        this.meService = meService;
        this.memberships = memberships;
    }

    @Test
    void knowsTheOwnerOfAPersonalWorkspace() {
        UUID workspace = personalWorkspaceOf(DEMO);
        assertThat(memberships.roleOf("kc-demo", workspace)).contains(Role.OWNER);
    }

    @Test
    void refusesSomeoneElsesWorkspace() {
        UUID othersWorkspace = personalWorkspaceOf(OTHER);
        personalWorkspaceOf(DEMO);
        assertThat(memberships.roleOf("kc-demo", othersWorkspace)).isEmpty();
    }

    @Test
    void refusesAWorkspaceThatDoesNotExist() {
        personalWorkspaceOf(DEMO);
        assertThat(memberships.roleOf("kc-demo", UUID.randomUUID())).isEmpty();
    }

    private UUID personalWorkspaceOf(SignedInUser user) {
        MeDto me = meService.findOrRegister(user);
        return me.workspaces().getFirst().id();
    }
}
