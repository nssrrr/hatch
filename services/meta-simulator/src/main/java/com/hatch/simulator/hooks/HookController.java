package com.hatch.simulator.hooks;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

// Each pretend business's own system, as far as Hatch's Webhook steps can tell: an https:// address that takes a POST
// and answers (PretendSystems). Open like a real business's would be (SecurityConfig).
@RestController
public class HookController {

    public static final String PATH = "/hooks/";

    // As much as Hatch's engine reads of an answer; a call bigger than this isn't one of Hatch's
    static final int MAX_BODY_BYTES = 64 * 1024;

    private final Businesses businesses;
    private final PretendSystems systems;

    HookController(Businesses businesses, PretendSystems systems) {
        this.businesses = businesses;
        this.systems = systems;
    }

    @PostMapping(PATH + "{hookName}")
    ResponseEntity<String> receive(@PathVariable String hookName, @RequestHeader HttpHeaders headers, InputStream body) throws IOException, InterruptedException {
        Business business = businesses.findByHookName(hookName).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No pretend business has a system at " + PATH + hookName));
        byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "A call can be at most " + MAX_BODY_BYTES + " bytes");
        HookAnswer answer = systems.answer(business, headers, bytes);
        return ResponseEntity.status(answer.status()).contentType(MediaType.APPLICATION_JSON).body(answer.body());
    }
}
