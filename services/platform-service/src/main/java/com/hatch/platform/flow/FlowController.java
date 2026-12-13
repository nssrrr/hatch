package com.hatch.platform.flow;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// The workspace comes from X-Workspace-Id, which the gateway checks against the user's memberships
@RestController
@RequestMapping("/api/flows")
class FlowController {

    private final FlowService flows;
    private final PublishService publishing;

    FlowController(FlowService flows, PublishService publishing) {
        this.flows = flows;
        this.publishing = publishing;
    }

    @GetMapping
    List<FlowSummaryDto> list() {
        return flows.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    FlowDto hatch(@RequestBody NewFlowRequest request) {
        return flows.hatch(request);
    }

    @GetMapping("/{flowId}")
    FlowDto get(@PathVariable UUID flowId) {
        return flows.get(flowId);
    }

    @PutMapping("/{flowId}")
    FlowDto saveDraft(@PathVariable UUID flowId, @RequestBody SaveFlowRequest request) {
        return flows.saveDraft(flowId, request);
    }

    @PostMapping("/{flowId}/publish")
    PublishedDto publish(@PathVariable UUID flowId, @AuthenticationPrincipal Jwt token) {
        return publishing.publish(flowId, token.getSubject());
    }

    @PostMapping("/{flowId}/unpublish")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unpublish(@PathVariable UUID flowId, @AuthenticationPrincipal Jwt token) {
        publishing.unpublish(flowId, token.getSubject());
    }
}
