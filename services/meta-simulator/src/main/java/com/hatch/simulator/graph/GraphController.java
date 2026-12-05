package com.hatch.simulator.graph;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The Graph API calls Hatch's connector makes, answered the way Meta answers them. Any API version is accepted
// (/v27.0/..., /v28.0/...), so moving Hatch to a newer version never breaks the simulator.
@RestController
@RequestMapping("/{version:v\\d+\\.\\d+}/{wabaId}")
class GraphController {

    private static final String BEARER = "Bearer ";

    private final Businesses businesses;

    GraphController(Businesses businesses) {
        this.businesses = businesses;
    }

    @GetMapping("/phone_numbers")
    PhoneNumbers phoneNumbers(@PathVariable String wabaId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Business business = authorise(authorization, wabaId, "get");
        return PhoneNumbers.of(business);
    }

    @PostMapping("/subscribed_apps")
    Success subscribe(@PathVariable String wabaId, @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Business business = authorise(authorization, wabaId, "post");
        businesses.subscribe(business);
        return new Success(true);
    }

    // Like Meta: the token is checked first, then whether that token can see the business account
    private Business authorise(String authorization, String wabaId, String method) {
        if (authorization == null || !authorization.startsWith(BEARER)) throw GraphException.missingToken();
        String token = authorization.substring(BEARER.length()).strip();
        Business business = businesses.findByAccessToken(token).orElseThrow(GraphException::invalidToken);
        if (!business.wabaId().equals(wabaId)) throw GraphException.unsupported(method, wabaId);
        return business;
    }

    record Success(boolean success) {
    }
}
