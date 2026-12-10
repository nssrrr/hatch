package com.hatch.connector.account;

import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.meta.MetaGraphClient;
import com.hatch.connector.meta.MetaPhoneNumber;
import com.hatch.events.AccountConnected;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
class WhatsAppAccountService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppAccountService.class);

    private final WhatsAppAccountRepository accounts;
    private final MetaGraphClient meta;
    private final TokenCipher cipher;
    private final RabbitTemplate events;
    private final ApplicationEventPublisher connectorEvents;

    WhatsAppAccountService(WhatsAppAccountRepository accounts, MetaGraphClient meta, TokenCipher cipher, RabbitTemplate events, ApplicationEventPublisher connectorEvents) {
        this.accounts = accounts;
        this.meta = meta;
        this.cipher = cipher;
        this.events = events;
        this.connectorEvents = connectorEvents;
    }

    List<WhatsAppAccountDto> list() {
        List<WhatsAppAccountDto> connected = new ArrayList<>();
        for (WhatsAppAccount account : accounts.findAllByOrderByConnectedAtAsc()) connected.add(WhatsAppAccountDto.from(account));
        return connected;
    }

    // Meta is asked first and outside any transaction, so a slow Meta never holds a database connection.
    // Encrypting comes before that, so a missing key fails before we change anything at Meta.
    WhatsAppAccountDto connect(UUID workspaceId, ConnectAccountRequest request) {
        String encryptedToken = cipher.encrypt(request.accessToken());
        MetaPhoneNumber number = meta.findPhoneNumber(request.wabaId(), request.phoneNumberId(), request.accessToken());
        meta.subscribeToWebhooks(request.wabaId(), request.accessToken());
        WhatsAppAccount account = accounts.findByPhoneNumberId(request.phoneNumberId()).orElseGet(() -> WhatsAppAccount.forNumber(request.phoneNumberId()));
        account.connect(request.wabaId(), number, encryptedToken);
        WhatsAppAccount saved = save(account);
        log.info("Workspace {} connected phone number ID {} ({})", workspaceId, saved.getPhoneNumberId(), saved.getDisplayNumber());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, AccountConnected.ROUTING_KEY, connectedEvent(workspaceId, saved));
        connectorEvents.publishEvent(new NumberConnected(saved.getWabaId()));
        return WhatsAppAccountDto.from(saved);
    }

    // The tenant filter hides other workspaces' numbers, so a number taken elsewhere only shows up as the unique key failing
    private WhatsAppAccount save(WhatsAppAccount account) {
        try {
            return accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException taken) {
            throw new NumberAlreadyConnectedException(account.getPhoneNumberId(), taken);
        }
    }

    private static AccountConnected connectedEvent(UUID workspaceId, WhatsAppAccount account) {
        return new AccountConnected(UUID.randomUUID(), workspaceId, Instant.now(), account.getPhoneNumberId(), account.getDisplayNumber(), account.getVerifiedName());
    }
}
