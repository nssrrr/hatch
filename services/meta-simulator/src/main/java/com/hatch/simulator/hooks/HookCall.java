package com.hatch.simulator.hooks;

import com.hatch.simulator.business.Business;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;

// One call Hatch made to a pretend business's system, for the page: the headers Hatch's Webhook calls carry, the body
// as sent, what its signature checked out as, and the status the system answered
public record HookCall(Instant at, String businessName, Map<String, String> headers, String body, HookSignature signature, int answeredStatus) {

    private static final List<String> SHOWN_HEADERS = List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.USER_AGENT, "X-Hatch-Delivery", HookSecrets.SIGNATURE_HEADER);

    static HookCall of(Business business, HttpHeaders headers, byte[] body, HookSignature signature, int answeredStatus) {
        Map<String, String> shown = new LinkedHashMap<>();
        for (String name : SHOWN_HEADERS) {
            String value = headers.getFirst(name);
            if (value != null) shown.put(name, value);
        }
        return new HookCall(Instant.now(), business.name(), shown, new String(body, StandardCharsets.UTF_8), signature, answeredStatus);
    }
}
