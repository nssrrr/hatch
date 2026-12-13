package com.hatch.platform.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// Through the API, as the app and the gateway call it. Everyone signs in through /api/me first, as the app does, and gets
// their own personal workspace, so tests never see each other's teams.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TeamApiTests {

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;

    TeamApiTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
    }

    @Test
    void theOwnerGetsAOneTimeLinkForTheAddress() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        ResultActions invited = invite(olive, workspace, "  Sam@Hatch.test ");
        invited.andExpectAll(status().isCreated(), jsonPath("$.invite.email").value("sam@hatch.test"), jsonPath("$.invite.invitedBy").value("Olive Owner"), jsonPath("$.token").isNotEmpty());
    }

    @Test
    void keepsOnlyAFingerprintOfTheLink() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        List<String> stored = jdbc.queryForList("SELECT token_hash FROM workspace_invites WHERE workspace_id = ?", String.class, workspace);
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst()).hasSize(64).doesNotContain(token);
    }

    @Test
    void onlyTheOwnerCanInvite() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        invite(sam, workspace, "max@hatch.test").andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("Only the workspace's owner can manage the team."));
    }

    @Test
    void refusesToInviteSomeoneAlreadyOnTheTeam() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        invite(olive, workspace, "OLIVE@hatch.test").andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("olive@hatch.test is already on this team."));
    }

    @Test
    void refusesSomethingThatIsNotAnEmailAddress() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        invite(olive, workspace, "Sam from support").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Enter an email address, like sara@example.com."));
    }

    @Test
    void showsWhoInvitedYouToWhichWorkspace() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        ResultActions preview = lookup(sam, signIn(sam), token);
        preview.andExpectAll(status().isOk(), jsonPath("$.workspaceName").value("Olive Owner's workspace"), jsonPath("$.invitedBy").value("Olive Owner"), jsonPath("$.email").value("sam@hatch.test"));
    }

    // The app sends the joiner's own current workspace as X-Workspace-Id; the invite's workspace is the one they join
    @Test
    void joinsTheWorkspaceAsAMember() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        accept(sam, signIn(sam), token).andExpect(status().isOk()).andExpect(jsonPath("$.workspaceId").value(workspace.toString())).andExpect(jsonPath("$.workspaceName").value("Olive Owner's workspace"));
        mockMvc.perform(get("/api/me").with(as(sam))).andExpect(jsonPath("$.workspaces[1].id").value(workspace.toString())).andExpect(jsonPath("$.workspaces[1].role").value("MEMBER"));
    }

    @Test
    void matchesTheAddressWhateverItsCase() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "Sam@Hatch.TEST");
        accept(sam, signIn(sam), token).andExpect(status().isOk());
    }

    @Test
    void anInviteWorksOnlyOnce() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        UUID samsOwn = signIn(sam);
        accept(sam, samsOwn, token).andExpect(status().isOk());
        accept(sam, samsOwn, token).andExpect(status().isNotFound());
    }

    @Test
    void someoneElsesAccountCannotUseTheLink() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person eve = newPerson("Eve Elsewhere", "eve@hatch.test");
        accept(eve, signIn(eve), token).andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("This invite is for sam@hatch.test. Sign in with that address to join."));
        mockMvc.perform(get("/api/me").with(as(eve))).andExpect(jsonPath("$.workspaces.length()").value(1));
    }

    @Test
    void anAccountWithAnUnconfirmedEmailCannotJoin() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newUnconfirmedPerson("Sam Teammate", "sam@hatch.test");
        accept(sam, signIn(sam), token).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("email-not-confirmed"));
        mockMvc.perform(get("/api/me").with(as(sam))).andExpect(jsonPath("$.workspaces.length()").value(1));
    }

    @Test
    void theInviteStillWorksOnceTheEmailIsConfirmed() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newUnconfirmedPerson("Sam Teammate", "sam@hatch.test");
        UUID samsWorkspace = signIn(sam);
        accept(sam, samsWorkspace, token).andExpect(status().isForbidden());
        accept(sam.confirmingTheirEmail(), samsWorkspace, token).andExpect(status().isOk()).andExpect(jsonPath("$.workspaceId").value(workspace.toString()));
    }

    @Test
    void aTokenThatDoesNotSayTheEmailIsConfirmedCountsAsUnconfirmed() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        RequestPostProcessor withoutTheClaim = jwt().jwt((jwtToken) -> jwtToken.subject(sam.keycloakId()).claim("name", sam.name()).claim("email", sam.email()));
        accept(withoutTheClaim, signIn(sam), token).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("email-not-confirmed"));
    }

    @Test
    void anExpiredInviteCannotBeUsed() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        jdbc.update("UPDATE workspace_invites SET expires_at = now() - interval '1 minute' WHERE workspace_id = ?", workspace);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        UUID samsOwn = signIn(sam);
        lookup(sam, samsOwn, token).andExpect(status().isGone());
        accept(sam, samsOwn, token).andExpect(status().isGone()).andExpect(jsonPath("$.detail").value("This invite has expired. Ask for a new link."));
    }

    @Test
    void aNewLinkReplacesTheOldOne() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String first = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        String second = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        UUID samsOwn = signIn(sam);
        lookup(sam, samsOwn, first).andExpect(status().isNotFound());
        lookup(sam, samsOwn, second).andExpect(status().isOk());
    }

    @Test
    void aMadeUpLinkFindsNothing() throws Exception {
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        lookup(sam, signIn(sam), "not-a-real-token").andExpect(status().isNotFound());
    }

    @Test
    void someoneAlreadyOnTheTeamJustGetsTheWorkspaceBack() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String token = tokenOf(invite(olive, workspace, "sam@hatch.test"));
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        UUID samsOwn = signIn(sam);
        jdbc.update("INSERT INTO workspace_members (workspace_id, user_id, role, joined_at) SELECT ?, id, 'MEMBER', now() FROM users WHERE keycloak_id = ?", workspace, sam.keycloakId());
        accept(sam, samsOwn, token).andExpect(status().isOk()).andExpect(jsonPath("$.workspaceId").value(workspace.toString()));
        mockMvc.perform(get("/api/me").with(as(sam))).andExpect(jsonPath("$.workspaces.length()").value(2));
    }

    @Test
    void anyMemberSeesTheTeamWithTheOwnerFirst() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        Person max = newPerson("Max Later", "max@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        joinThroughAnInvite(olive, workspace, max);
        ResultActions team = mockMvc.perform(inWorkspace(sam, workspace, get("/api/workspaces/members")));
        team.andExpect(status().isOk()).andExpect(jsonPath("$[*].name", contains("Olive Owner", "Sam Teammate", "Max Later"))).andExpect(jsonPath("$[*].role", contains("OWNER", "MEMBER", "MEMBER")));
    }

    @Test
    void listsPendingInvitesNewestFirst() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        invite(olive, workspace, "sam@hatch.test").andExpect(status().isCreated());
        invite(olive, workspace, "max@hatch.test").andExpect(status().isCreated());
        ResultActions pending = pendingInvites(olive, workspace);
        pending.andExpectAll(status().isOk(), jsonPath("$[*].email", contains("max@hatch.test", "sam@hatch.test")), jsonPath("$[0].invitedBy").value("Olive Owner"), jsonPath("$[0].expired").value(false));
    }

    @Test
    void keepsAnExpiredInviteListedAsExpired() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        invite(olive, workspace, "sam@hatch.test").andExpect(status().isCreated());
        jdbc.update("UPDATE workspace_invites SET expires_at = now() - interval '1 minute' WHERE workspace_id = ?", workspace);
        pendingInvites(olive, workspace).andExpect(jsonPath("$[0].email").value("sam@hatch.test")).andExpect(jsonPath("$[0].expired").value(true));
    }

    @Test
    void aUsedInviteLeavesTheList() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        joinThroughAnInvite(olive, workspace, newPerson("Sam Teammate", "sam@hatch.test"));
        pendingInvites(olive, workspace).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aRevokedLinkStopsWorking() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        ResultActions invited = invite(olive, workspace, "sam@hatch.test");
        String token = tokenOf(invited);
        revoke(olive, workspace, inviteIdOf(invited)).andExpect(status().isNoContent());
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        lookup(sam, signIn(sam), token).andExpect(status().isNotFound());
        pendingInvites(olive, workspace).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void onlyTheOwnerCanRevoke() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        String maxsInvite = inviteIdOf(invite(olive, workspace, "max@hatch.test"));
        revoke(sam, workspace, maxsInvite).andExpect(status().isForbidden());
        pendingInvites(olive, workspace).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void anotherWorkspacesInviteCannotBeRevoked() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        String samsInvite = inviteIdOf(invite(olive, workspace, "sam@hatch.test"));
        Person eve = newPerson("Eve Elsewhere", "eve@hatch.test");
        revoke(eve, signIn(eve), samsInvite).andExpect(status().isNotFound());
        pendingInvites(olive, workspace).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void aNewTeammateShowsUpOnTheFeed() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        joinThroughAnInvite(olive, workspace, newPerson("Sam Teammate", "sam@hatch.test"));
        ResultActions feed = mockMvc.perform(inWorkspace(olive, workspace, get("/api/activity")));
        feed.andExpect(jsonPath("$[0].kind").value("MEMBER_JOINED")).andExpect(jsonPath("$[0].actor.name").value("Sam Teammate"));
    }

    @Test
    void theOwnerRemovesAMember() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        removeFromTeam(olive, workspace, userIdOf(sam)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/me").with(as(sam))).andExpect(jsonPath("$.workspaces.length()").value(1));
        teamOf(olive, workspace).andExpect(jsonPath("$[*].name", contains("Olive Owner")));
    }

    @Test
    void aMemberCanLeave() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        removeFromTeam(sam, workspace, userIdOf(sam)).andExpect(status().isNoContent());
        teamOf(olive, workspace).andExpect(jsonPath("$[*].name", contains("Olive Owner")));
    }

    @Test
    void aMemberCannotRemoveSomeoneElse() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        Person max = newPerson("Max Later", "max@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        joinThroughAnInvite(olive, workspace, max);
        removeFromTeam(sam, workspace, userIdOf(max)).andExpect(status().isForbidden());
        teamOf(olive, workspace).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void theOwnerCannotLeave() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        removeFromTeam(olive, workspace, userIdOf(olive)).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("The workspace's owner can't leave it or be removed."));
    }

    @Test
    void removingSomeoneNotOnTheTeamFindsNothing() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person eve = newPerson("Eve Elsewhere", "eve@hatch.test");
        signIn(eve);
        removeFromTeam(olive, workspace, userIdOf(eve)).andExpect(status().isNotFound());
    }

    @Test
    void someoneWhoLeftAndCameBackIsOnTheFeedTwice() throws Exception {
        Person olive = newPerson("Olive Owner", "olive@hatch.test");
        UUID workspace = signIn(olive);
        Person sam = newPerson("Sam Teammate", "sam@hatch.test");
        joinThroughAnInvite(olive, workspace, sam);
        removeFromTeam(sam, workspace, userIdOf(sam)).andExpect(status().isNoContent());
        joinThroughAnInvite(olive, workspace, sam);
        ResultActions feed = mockMvc.perform(inWorkspace(olive, workspace, get("/api/activity")));
        feed.andExpect(jsonPath("$[?(@.kind == 'MEMBER_JOINED')].actor.name", contains("Sam Teammate", "Sam Teammate")));
    }

    private record Person(String keycloakId, String name, String email, boolean emailConfirmed) {

        Person confirmingTheirEmail() {
            return new Person(keycloakId, name, email, true);
        }
    }

    private static Person newPerson(String name, String email) {
        return new Person("kc-" + UUID.randomUUID(), name, email, true);
    }

    private static Person newUnconfirmedPerson(String name, String email) {
        return new Person("kc-" + UUID.randomUUID(), name, email, false);
    }

    // Signing in registers them and their personal workspace, which is returned
    private UUID signIn(Person person) throws Exception {
        ResultActions me = mockMvc.perform(get("/api/me").with(as(person)));
        me.andExpect(status().isOk());
        return UUID.fromString(JsonPath.read(bodyOf(me), "$.workspaces[0].id"));
    }

    private void joinThroughAnInvite(Person owner, UUID workspace, Person joiner) throws Exception {
        String token = tokenOf(invite(owner, workspace, joiner.email()));
        accept(joiner, signIn(joiner), token).andExpect(status().isOk());
    }

    private ResultActions invite(Person owner, UUID workspace, String email) throws Exception {
        return mockMvc.perform(inWorkspace(owner, workspace, post("/api/workspaces/invites")).content("{\"email\": \"" + email + "\"}"));
    }

    private ResultActions lookup(Person person, UUID currentWorkspace, String token) throws Exception {
        return mockMvc.perform(inWorkspace(person, currentWorkspace, post("/api/invites/lookup")).content("{\"token\": \"" + token + "\"}"));
    }

    private ResultActions accept(Person person, UUID currentWorkspace, String token) throws Exception {
        return accept(as(person), currentWorkspace, token);
    }

    private ResultActions accept(RequestPostProcessor signedIn, UUID currentWorkspace, String token) throws Exception {
        return mockMvc.perform(inWorkspaceWith(signedIn, currentWorkspace, post("/api/invites/accept")).content("{\"token\": \"" + token + "\"}"));
    }

    private ResultActions pendingInvites(Person person, UUID workspace) throws Exception {
        return mockMvc.perform(inWorkspace(person, workspace, get("/api/workspaces/invites")));
    }

    private ResultActions teamOf(Person person, UUID workspace) throws Exception {
        return mockMvc.perform(inWorkspace(person, workspace, get("/api/workspaces/members")));
    }

    private ResultActions removeFromTeam(Person person, UUID workspace, String userId) throws Exception {
        return mockMvc.perform(inWorkspace(person, workspace, delete("/api/workspaces/members/" + userId)));
    }

    // Hatch's user ID, as /api/me gives it (not the Keycloak ID)
    private String userIdOf(Person person) throws Exception {
        return JsonPath.read(bodyOf(mockMvc.perform(get("/api/me").with(as(person)))), "$.id");
    }

    private ResultActions revoke(Person person, UUID workspace, String inviteId) throws Exception {
        return mockMvc.perform(inWorkspace(person, workspace, delete("/api/workspaces/invites/" + inviteId)));
    }

    private static String inviteIdOf(ResultActions invited) throws Exception {
        invited.andExpect(status().isCreated());
        return JsonPath.read(bodyOf(invited), "$.invite.id");
    }

    private static String tokenOf(ResultActions invited) throws Exception {
        invited.andExpect(status().isCreated());
        return JsonPath.read(bodyOf(invited), "$.token");
    }

    private static String bodyOf(ResultActions response) throws Exception {
        return response.andReturn().getResponse().getContentAsString();
    }

    private static MockHttpServletRequestBuilder inWorkspace(Person person, UUID workspace, MockHttpServletRequestBuilder request) {
        return inWorkspaceWith(as(person), workspace, request);
    }

    private static MockHttpServletRequestBuilder inWorkspaceWith(RequestPostProcessor signedIn, UUID workspace, MockHttpServletRequestBuilder request) {
        return request.with(signedIn).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace.toString()).contentType(MediaType.APPLICATION_JSON);
    }

    private static RequestPostProcessor as(Person person) {
        return jwt().jwt((token) -> token.subject(person.keycloakId()).claim("name", person.name()).claim("email", person.email()).claim("email_verified", person.emailConfirmed()));
    }
}
