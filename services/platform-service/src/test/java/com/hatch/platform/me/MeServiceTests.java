package com.hatch.platform.me;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.user.UserRepository;
import com.hatch.platform.workspace.Role;
import com.hatch.platform.workspace.WorkspaceRepository;
import com.hatch.platform.workspace.WorkspaceSummary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

// Real Postgres, real Flyway migration. Each test rolls back, so they don't see each other's users.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class MeServiceTests {

    private static final SignedInUser DEMO = new SignedInUser("kc-demo", "Demo Owner", "Demo", "demo@hatch.test");
    private static final SignedInUser OTHER = new SignedInUser("kc-other", "Other Person", "Other", "other@hatch.test");

    private final MeService meService;
    private final UserRepository users;
    private final WorkspaceRepository workspaces;

    MeServiceTests(@Autowired MeService meService, @Autowired UserRepository users, @Autowired WorkspaceRepository workspaces) {
        this.meService = meService;
        this.users = users;
        this.workspaces = workspaces;
    }

    @Test
    void createsUserAndPersonalWorkspaceOnFirstSignIn() {
        MeDto me = meService.findOrRegister(DEMO);
        assertThat(me.name()).isEqualTo("Demo Owner");
        assertThat(me.email()).isEqualTo("demo@hatch.test");
        assertThat(me.workspaces()).extracting(WorkspaceSummary::name, WorkspaceSummary::role).containsExactly(tuple("Demo's workspace", Role.OWNER));
    }

    @Test
    void createsNothingNewOnLaterSignIns() {
        MeDto first = meService.findOrRegister(DEMO);
        MeDto second = meService.findOrRegister(DEMO);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.workspaces()).isEqualTo(first.workspaces());
        assertThat(users.count()).isEqualTo(1);
        assertThat(workspaces.count()).isEqualTo(1);
    }

    @Test
    void givesEachUserTheirOwnWorkspace() {
        MeDto demo = meService.findOrRegister(DEMO);
        MeDto other = meService.findOrRegister(OTHER);
        assertThat(other.workspaces()).extracting(WorkspaceSummary::name).containsExactly("Other's workspace");
        assertThat(demo.workspaces()).doesNotContainAnyElementsOf(other.workspaces());
    }

    @Test
    void keepsTheProfileInStepWithKeycloak() {
        meService.findOrRegister(DEMO);
        MeDto renamed = meService.findOrRegister(new SignedInUser("kc-demo", "Demo Renamed", "Demo", "renamed@hatch.test"));
        assertThat(renamed.name()).isEqualTo("Demo Renamed");
        assertThat(renamed.email()).isEqualTo("renamed@hatch.test");
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void namesTheWorkspaceAfterTheFullNameWhenThereIsNoFirstName() {
        MeDto me = meService.findOrRegister(new SignedInUser("kc-mono", "Cher", null, "cher@hatch.test"));
        assertThat(me.workspaces()).extracting(WorkspaceSummary::name).containsExactly("Cher's workspace");
    }
}
