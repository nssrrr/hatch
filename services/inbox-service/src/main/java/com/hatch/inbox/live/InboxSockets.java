package com.hatch.inbox.live;

import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.SessionLimitExceededException;
import org.springframework.web.socket.handler.TextWebSocketHandler;

// The browsers' open inbox sockets, per workspace. Each one only ever receives {"conversationId": "…"}: the browser then
// reloads that conversation over REST, where the user's token and membership are checked again. So a socket that outlives
// its user's token or membership leaks nothing. The workspace comes in X-Workspace-Id, which the gateway sets from
// ?workspace= after checking the user belongs to it. One inbox-service instance, so the sockets live in its memory.
@Component
class InboxSockets extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(InboxSockets.class);

    // A browser that stops reading gets dropped instead of holding up the pushes to everyone else
    private static final int SEND_TIME_LIMIT_MILLIS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 64 * 1024;
    private static final String WORKSPACE = "workspace";

    private final Map<UUID, Map<String, WebSocketSession>> socketsByWorkspace = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession socket) throws IOException {
        UUID workspaceId = workspaceOf(socket);
        if (workspaceId == null) {
            socket.close(CloseStatus.POLICY_VIOLATION.withReason("No workspace"));
            return;
        }
        socket.getAttributes().put(WORKSPACE, workspaceId);
        WebSocketSession concurrent = new ConcurrentWebSocketSessionDecorator(socket, SEND_TIME_LIMIT_MILLIS, BUFFER_LIMIT_BYTES);
        socketsByWorkspace.computeIfAbsent(workspaceId, (id) -> new ConcurrentHashMap<>()).put(socket.getId(), concurrent);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        Object workspaceId = socket.getAttributes().get(WORKSPACE);
        if (workspaceId == null) return;
        socketsByWorkspace.getOrDefault(workspaceId, Map.of()).remove(socket.getId());
    }

    // After commit, so the browser's reload finds the change. Never throws: a socket that can't be reached reconnects and
    // catches up on its own, and the change it missed is already stored.
    @TransactionalEventListener
    void push(ConversationChanged change) {
        TextMessage message = new TextMessage("{\"conversationId\":\"" + change.conversationId() + "\"}");
        for (WebSocketSession socket : socketsOf(change.workspaceId())) {
            send(socket, message);
        }
    }

    private Collection<WebSocketSession> socketsOf(UUID workspaceId) {
        Map<String, WebSocketSession> sockets = socketsByWorkspace.get(workspaceId);
        if (sockets == null) return List.of();
        return sockets.values();
    }

    private static void send(WebSocketSession socket, TextMessage message) {
        try {
            socket.sendMessage(message);
        } catch (IOException | SessionLimitExceededException | IllegalStateException unreachable) {
            log.warn("Couldn't push to inbox socket {}; the browser reconnects and catches up", socket.getId(), unreachable);
        }
    }

    private static UUID workspaceOf(WebSocketSession socket) {
        String header = socket.getHandshakeHeaders().getFirst(WorkspaceTenantResolver.WORKSPACE_HEADER);
        if (header == null) return null;
        return UUID.fromString(header);
    }
}
