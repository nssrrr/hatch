package com.hatch.inbox.live;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

// /ws/inbox, behind the same security as the REST API: the handshake needs the token the gateway relays.
// Any origin: the gateway rewrites the Host header, so Spring's same-origin check would refuse every browser. Another site
// still can't open a signed-in socket, because the gateway's session cookie is SameSite=Lax and isn't sent with it.
@Configuration
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final InboxSockets inboxSockets;

    WebSocketConfig(InboxSockets inboxSockets) {
        this.inboxSockets = inboxSockets;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(inboxSockets, "/ws/inbox").setAllowedOriginPatterns("*");
    }
}
