package com.hatch.connector.sending;

import com.hatch.connector.account.AccessTokens;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.meta.MetaGraphClient;
import com.hatch.connector.meta.MetaRejectedException;
import com.hatch.connector.meta.MetaInteractiveMessage;
import com.hatch.connector.meta.MetaTemplateMessage;
import com.hatch.connector.template.SendableTemplates;
import com.hatch.connector.template.TemplateNotSendableException;
import com.hatch.connector.window.ReplyWindows;
import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.events.MessageStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

// Sends a message.send through Meta with the workspace's own access token, then publishes message.sent with Meta's
// wamid. A message Meta refuses, or can't be reached for, ends as message.status FAILED with a reason for the sender,
// and so do a text to a customer whose 24-hour window has closed and a template that isn't fit to send, which never
// reach Meta. A template needs no open window: it's how a business writes to a customer who has gone quiet.
@Service
class OutgoingMessageService {

    private static final Logger log = LoggerFactory.getLogger(OutgoingMessageService.class);

    static final String META_UNREACHABLE = "WhatsApp couldn't be reached, so the message wasn't sent. Try again in a moment.";
    // The inbox says the same when it refuses a reply itself
    static final String WINDOW_CLOSED = "It's been more than 24 hours since this customer last wrote, so WhatsApp only allows templates. You can reply freely once they write again.";
    // No answer or a 5xx: the first try plus two more
    private static final int META_TRIES = 3;

    private final SentMessageRepository sentMessages;
    private final AccessTokens accessTokens;
    private final ReplyWindows replyWindows;
    private final SendableTemplates sendableTemplates;
    private final MetaGraphClient meta;
    private final RabbitTemplate events;
    private final RetryTemplate retry = new RetryTemplate(whileMetaIsUnreachable());

    OutgoingMessageService(SentMessageRepository sentMessages, AccessTokens accessTokens, ReplyWindows replyWindows, SendableTemplates sendableTemplates, MetaGraphClient meta, RabbitTemplate events) {
        this.sentMessages = sentMessages;
        this.accessTokens = accessTokens;
        this.replyWindows = replyWindows;
        this.sendableTemplates = sendableTemplates;
        this.meta = meta;
        this.events = events;
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent by messageId: a message.send delivered again
    // after it was sent is skipped. Our own failures (database, RabbitMQ) throw, so the listener tries again and then
    // dead-letters. If the commit fails after Meta accepted the message, the retry sends it twice: WhatsApp's API has no
    // idempotency key to stop that.
    @Transactional
    void send(MessageSend request) {
        if (sentMessages.existsById(request.messageId())) {
            log.info("Skipped message {}: already sent", request.messageId());
            return;
        }
        String accessToken = accessTokens.of(request.phoneNumberId());
        if (request.template() == null && !replyWindows.isOpen(request.phoneNumberId(), request.to(), Instant.now())) {
            log.warn("Refused message {}: the 24-hour reply window on phone number ID {} is closed", request.messageId(), request.phoneNumberId());
            publishFailed(request, WINDOW_CLOSED);
            return;
        }
        try {
            String wamid = sendToMeta(request, accessToken);
            publishSent(request, wamid);
        } catch (TemplateNotSendableException notSendable) {
            log.warn("Refused message {}: {}", request.messageId(), notSendable.getMessage());
            publishFailed(request, notSendable.getMessage());
        } catch (MetaRejectedException refused) {
            log.warn("Meta refused message {}: {}", request.messageId(), refused.getMessage());
            publishFailed(request, refused.getMessage());
        } catch (RestClientException unreachable) {
            log.warn("Meta couldn't be reached for message {}, after {} tries", request.messageId(), META_TRIES, unreachable);
            publishFailed(request, META_UNREACHABLE);
        }
    }

    private String sendToMeta(MessageSend request, String accessToken) {
        if (request.interactive() != null) return sendInteractive(request, accessToken);
        if (request.template() != null) return sendTemplate(request, accessToken);
        return retry.invoke(() -> meta.sendText(request.phoneNumberId(), request.to(), request.text(), accessToken));
    }

    // Checked against our synced copy first, so a template Meta would refuse never leaves
    private String sendTemplate(MessageSend request, String accessToken) {
        MessageSend.Template template = request.template();
        sendableTemplates.check(request.phoneNumberId(), template);
        MetaTemplateMessage message = MetaTemplateMessage.of(template.name(), template.language(), template.headerValues(), template.bodyValues());
        return retry.invoke(() -> meta.sendTemplate(request.phoneNumberId(), request.to(), message, accessToken));
    }

    private String sendInteractive(MessageSend request, String accessToken) {
        MetaInteractiveMessage message = MetaInteractiveMessage.of(request.interactive(), request.text());
        return retry.invoke(() -> meta.sendInteractive(request.phoneNumberId(), request.to(), message, accessToken));
    }

    // No answer or a 5xx may pass, so Meta gets more tries, a second and then two seconds apart. A refusal (4xx) would
    // only be refused again.
    private static RetryPolicy whileMetaIsUnreachable() {
        RetryPolicy.Builder policy = RetryPolicy.builder().includes(RestClientException.class);
        policy.maxRetries(META_TRIES - 1).delay(Duration.ofSeconds(1)).multiplier(2);
        return policy.build();
    }

    private void publishSent(MessageSend request, String wamid) {
        sentMessages.save(SentMessage.acceptedByMeta(request.messageId(), wamid));
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSent.ROUTING_KEY, new MessageSent(UUID.randomUUID(), request.workspaceId(), Instant.now(), request.messageId(), wamid));
        log.info("Sent message {} from phone number ID {} as {}", request.messageId(), request.phoneNumberId(), wamid);
    }

    private void publishFailed(MessageSend request, String reason) {
        Instant now = Instant.now();
        MessageStatus status = new MessageStatus(UUID.randomUUID(), request.workspaceId(), now, request.messageId(), null, MessageStatus.Status.FAILED, reason, now);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageStatus.ROUTING_KEY, status);
    }
}
