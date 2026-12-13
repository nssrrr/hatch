package com.hatch.engine.run;

import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.flow.WebhookNode;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

// Makes the calls Webhook steps asked for, on a few threads of its own, so the message listener never waits on a
// business's system. A call is made once, never retried: the customer is waiting, and the bot builder decides where
// "didn't work" leads to. The answer then wakes the run in a transaction of its own, unless it no longer sleeps on that call.
@Component
class WebhookCalls {

    private static final Logger log = LoggerFactory.getLogger(WebhookCalls.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(10);
    private static final int CALLERS = 4;
    private static final int WAITING_CALLS = 100;
    private static final String USER_AGENT = "Hatch-Webhooks/1";
    private static final String SIGNATURE_HEADER = "X-Hatch-Signature-256";
    // Plenty for an order's status or a customer record; a bigger answer counts as didn't work
    static final int MAX_ANSWER_BYTES = 64 * 1024;

    private final WebhookAddresses addresses;
    private final FlowRunRepository runs;
    private final FlowRunner runner;
    private final TransactionTemplate transactions;
    private final JsonMapper jsonMapper;
    // Never follows a redirect: the address it points to would skip WebhookAddresses' check
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build();
    // A burst of slow systems waits its turn in the queue; past that, the run goes on by didn't work at its deadline
    private final ThreadPoolExecutor callers = new ThreadPoolExecutor(CALLERS, CALLERS, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(WAITING_CALLS));

    WebhookCalls(WebhookAddresses addresses, FlowRunRepository runs, FlowRunner runner, PlatformTransactionManager transactionManager, JsonMapper jsonMapper) {
        this.addresses = addresses;
        this.runs = runs;
        this.runner = runner;
        this.transactions = new TransactionTemplate(transactionManager);
        this.jsonMapper = jsonMapper;
    }

    // After commit only: a message that rolls back and is tried again asks for the call again, so it's made once
    @TransactionalEventListener
    void callOnceCommitted(WebhookCallDue call) {
        try {
            callers.execute(() -> callAndCarryOn(call));
        } catch (RejectedExecutionException full) {
            log.warn("{} webhook calls are already waiting; run {} goes on by didn't work at {}", WAITING_CALLS, call.runId(), call.deadline());
        }
    }

    @PreDestroy
    void stop() {
        callers.shutdownNow();
    }

    // The deadline is the safety net for every way this can go wrong: DueRuns wakes the run by didn't work then
    private void callAndCarryOn(WebhookCallDue call) {
        try {
            WebhookAnswer answer = answerTo(call);
            WorkspaceScope.run(call.workspaceId(), () -> transactions.executeWithoutResult(status -> carryOn(call, answer)));
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            log.warn("The engine stopped during run {}'s webhook call; the run goes on by didn't work at {}", call.runId(), call.deadline());
        } catch (RuntimeException failure) {
            log.error("Couldn't carry on run {} after its webhook call; it goes on by didn't work at {}", call.runId(), call.deadline(), failure);
        }
    }

    private WebhookAnswer answerTo(WebhookCallDue call) throws InterruptedException {
        try {
            HttpResponse<byte[]> response = post(call);
            log.info("Webhook step {} of run {} got {}", call.nodeId(), call.runId(), response.statusCode());
            if (response.statusCode() < 200 || response.statusCode() >= 300) return WebhookAnswer.DIDNT_WORK;
            return new WebhookAnswer(WebhookNode.WORKED, AnswerPaths.kept(response.body(), call.saves(), jsonMapper));
        } catch (WebhookCallFailedException | IOException failed) {
            log.info("Webhook step {} of run {} failed: {}", call.nodeId(), call.runId(), failed.toString());
            return WebhookAnswer.DIDNT_WORK;
        }
    }

    private HttpResponse<byte[]> post(WebhookCallDue call) throws IOException, InterruptedException {
        URI address = addresses.checked(call.url());
        HttpRequest.Builder request = HttpRequest.newBuilder(address).timeout(ANSWER_TIMEOUT);
        request.header("Content-Type", "application/json");
        request.header("User-Agent", USER_AGENT);
        request.header("X-Hatch-Delivery", call.deliveryId().toString());
        request.header(SIGNATURE_HEADER, call.signature());
        request.POST(HttpRequest.BodyPublishers.ofString(call.body()));
        HttpResponse.BodyHandler<byte[]> capped = HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), MAX_ANSWER_BYTES);
        return wholeAnswer(http.sendAsync(request.build(), capped));
    }

    // The request's own timeout only covers the headers. Waiting here covers the body too, so a system that sends it a
    // trickle at a time can't hold a caller.
    private static HttpResponse<byte[]> wholeAnswer(CompletableFuture<HttpResponse<byte[]>> answer) throws IOException, InterruptedException {
        try {
            return answer.get(ANSWER_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            answer.cancel(true);
            throw new HttpTimeoutException("No whole answer within " + ANSWER_TIMEOUT.toSeconds() + " s");
        } catch (ExecutionException failed) {
            throw new IOException(failed.getCause().toString(), failed.getCause());
        }
    }

    private void carryOn(WebhookCallDue call, WebhookAnswer answer) {
        FlowRun run = runs.findWithLockById(call.runId()).orElseThrow(() -> new IllegalStateException("No run " + call.runId() + " to carry on after its webhook call"));
        if (!run.isAsleepOn(call.nodeId(), call.deadline())) {
            log.info("Run {} no longer waits on webhook step {}: its deadline passed, or it was cancelled", call.runId(), call.nodeId());
            return;
        }
        runner.webhookAnswered(run, answer.port(), answer.kept());
    }

    // Which way the run goes on, and the values saved from an answer that worked
    private record WebhookAnswer(String port, Map<String, String> kept) {

        static final WebhookAnswer DIDNT_WORK = new WebhookAnswer(WebhookNode.DIDNT_WORK, Map.of());
    }
}
