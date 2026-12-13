package com.hatch.simulator.hooks;

import com.hatch.simulator.business.Business;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

// What a pretend business's system does with one of Hatch's Webhook calls: checks its signature, keeps it for the page,
// and answers the way the page set, after the set wait. A call that doesn't check out is still answered: the page is
// for seeing what Hatch sends.
@Component
public class PretendSystems {

    private final HookCalls calls;
    private final HookAnswers answers;
    private final HookSecrets secrets;

    PretendSystems(HookCalls calls, HookAnswers answers, HookSecrets secrets) {
        this.calls = calls;
        this.answers = answers;
        this.secrets = secrets;
    }

    HookAnswer answer(Business business, HttpHeaders headers, byte[] body) throws InterruptedException {
        HookSignature signature = secrets.check(business, headers.getFirst(HookSecrets.SIGNATURE_HEADER), body);
        HookAnswer answer = answers.of(business);
        calls.add(HookCall.of(business, headers, body, signature, answer.status()));
        // A slow system, on purpose: the request thread just waits, which is fine for a test tool's few calls
        Thread.sleep(answer.delaySeconds() * 1000L);
        return answer;
    }
}
