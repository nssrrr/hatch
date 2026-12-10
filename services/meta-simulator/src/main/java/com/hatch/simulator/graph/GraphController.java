package com.hatch.simulator.graph;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.phone.ChatMessage;
import com.hatch.simulator.phone.Phone;
import com.hatch.simulator.template.Templates;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

// The Graph API calls Hatch's connector makes, answered the way Meta answers them. Any API version is accepted
// (/v27.0/..., /v28.0/...), so moving Hatch to a newer version never breaks the simulator.
@RestController
@RequestMapping("/{version:v\\d+\\.\\d+}")
class GraphController {

    private static final String BEARER = "Bearer ";

    private final Businesses businesses;
    private final Phone phone;
    private final Templates templates;

    GraphController(Businesses businesses, Phone phone, Templates templates) {
        this.businesses = businesses;
        this.phone = phone;
        this.templates = templates;
    }

    @GetMapping("/{wabaId}/phone_numbers")
    PhoneNumbers phoneNumbers(@PathVariable String wabaId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Business business = authorise(authorization);
        if (!business.wabaId().equals(wabaId)) throw GraphException.unsupported("get", wabaId);
        return PhoneNumbers.of(business);
    }

    // Every template of the business account, whatever its status, a page at a time. Meta returns only the fields asked
    // for; the simulator always returns the ones Hatch asks for.
    @GetMapping("/{wabaId}/message_templates")
    MessageTemplates messageTemplates(@PathVariable String wabaId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization, @RequestParam(defaultValue = "" + MessageTemplates.DEFAULT_LIMIT) int limit, @RequestParam(required = false) String after) {
        Business business = authorise(authorization);
        if (!business.wabaId().equals(wabaId)) throw GraphException.unsupported("get", wabaId);
        return MessageTemplates.page(templates.of(business), after, limit, ServletUriComponentsBuilder.fromCurrentRequest());
    }

    @PostMapping("/{wabaId}/subscribed_apps")
    Success subscribe(@PathVariable String wabaId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Business business = authorise(authorization);
        if (!business.wabaId().equals(wabaId)) throw GraphException.unsupported("post", wabaId);
        businesses.subscribe(business);
        return new Success(true);
    }

    // The business writes to a customer: the message lands on the pretend phone
    @PostMapping("/{phoneNumberId}/messages")
    AcceptedMessages sendMessage(@PathVariable String phoneNumberId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization, @RequestBody OutgoingMessage request) {
        Business business = authorise(authorization);
        if (!business.phoneNumberId().equals(phoneNumberId)) throw GraphException.unsupported("post", phoneNumberId);
        request.check();
        ChatMessage message = phone.receive(business, request.to(), request.text().body());
        return AcceptedMessages.of(request.to(), message);
    }

    // Like Meta: the token is checked first, then (by each call) whether that token can see the object it asks about
    private Business authorise(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER)) throw GraphException.missingToken();
        String token = authorization.substring(BEARER.length()).strip();
        return businesses.findByAccessToken(token).orElseThrow(GraphException::invalidToken);
    }

    record Success(boolean success) {
    }
}
