package com.smartclinic.realtime;

import com.smartclinic.identity.service.JwtService;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * WebSocket security (blueprint 5.3 "unauthorized WebSocket channel"):
 * - CONNECT must carry a valid access token ("Authorization: Bearer …"); otherwise the connection is refused.
 * - Clients may only SUBSCRIBE to their own user queues (/user/queue/**). There are no shared topics,
 *   so nobody can listen to another user's or clinic's events.
 * - Clients never SEND over the socket; all writes go through the REST API where permissions are enforced.
 */
@Component
public class RealtimeAuthInterceptor implements ChannelInterceptor {
    private final JwtService jwt;

    public RealtimeAuthInterceptor(JwtService jwt) { this.jwt = jwt; }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (acc == null || acc.getCommand() == null) return message;
        switch (acc.getCommand()) {
            case CONNECT -> {
                String header = acc.getFirstNativeHeader("Authorization");
                String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
                var user = token == null ? java.util.Optional.<com.smartclinic.identity.service.AuthUser>empty() : jwt.parse(token);
                if (user.isEmpty()) throw new MessagingException("Unauthorized");
                acc.setUser(new StompPrincipal(user.get().userId()));
            }
            case SUBSCRIBE -> {
                String dest = acc.getDestination();
                if (acc.getUser() == null || dest == null || !dest.startsWith("/user/queue/")) {
                    throw new MessagingException("Forbidden destination");
                }
            }
            case SEND -> throw new MessagingException("Sending over the socket is not allowed; use the API");
            default -> { }
        }
        return message;
    }
}
