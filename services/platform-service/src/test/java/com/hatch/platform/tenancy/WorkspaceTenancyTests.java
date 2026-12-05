package com.hatch.platform.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.platform.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

// Each step runs in its own transaction, as a separate request would, because Hibernate fixes the tenant when a session opens
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class WorkspaceTenancyTests {

    private final TenantProbeRepository probes;
    private final TransactionTemplate transactions;

    WorkspaceTenancyTests(@Autowired TenantProbeRepository probes, @Autowired TransactionTemplate transactions) {
        this.probes = probes;
        this.transactions = transactions;
    }

    @AfterEach
    void forgetTheRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void seesOnlyTheCurrentWorkspacesRows() {
        UUID ours = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        inWorkspace(ours, () -> probes.save(TenantProbe.labelled("ours")));
        inWorkspace(theirs, () -> probes.save(TenantProbe.labelled("theirs")));
        assertThat(inWorkspace(ours, this::labels)).containsExactly("ours");
        assertThat(inWorkspace(theirs, this::labels)).containsExactly("theirs");
    }

    @Test
    void stampsNewRowsWithTheCurrentWorkspace() {
        UUID ours = UUID.randomUUID();
        TenantProbe saved = inWorkspace(ours, () -> probes.save(TenantProbe.labelled("stamped")));
        assertThat(saved.getWorkspaceId()).isEqualTo(ours);
    }

    @Test
    void cannotLoadAnotherWorkspacesRowById() {
        UUID ours = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        TenantProbe saved = inWorkspace(ours, () -> probes.save(TenantProbe.labelled("private")));
        Optional<TenantProbe> fromTheirSide = inWorkspace(theirs, () -> probes.findById(saved.getId()));
        assertThat(fromTheirSide).isEmpty();
    }

    @Test
    void seesNoWorkspaceDataOutsideAWorkspaceRequest() {
        inWorkspace(UUID.randomUUID(), () -> probes.save(TenantProbe.labelled("hidden")));
        List<String> outside = transactions.execute((status) -> labels());
        assertThat(outside).doesNotContain("hidden");
    }

    private List<String> labels() {
        List<String> labels = new ArrayList<>();
        for (TenantProbe probe : probes.findAll()) labels.add(probe.getLabel());
        return labels;
    }

    private <T> T inWorkspace(UUID workspaceId, Supplier<T> work) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        T result = transactions.execute((status) -> work.get());
        RequestContextHolder.resetRequestAttributes();
        return result;
    }
}
