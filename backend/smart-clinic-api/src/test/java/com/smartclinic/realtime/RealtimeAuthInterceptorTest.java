package com.smartclinic.realtime;

import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.service.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Blueprint 5.3: "User attempts to access an unauthorized WebSocket channel" must be rejected. */
class RealtimeAuthInterceptorTest {
    final JwtService jwt = new JwtService(new AppProperties(
            new AppProperties.Security("unit-test-secret-at-least-32-bytes-long!!", Duration.ofMinutes(15), Duration.ofDays(1),
                    false, null, null, List.of()), null, null, null, null, null, null, null, null, null, null, null, null, null, null));
    final RealtimeAuthInterceptor interceptor = new RealtimeAuthInterceptor(jwt);

    private Message<byte[]> frame(StompCommand cmd, String token, String destination, StompPrincipal user) {
        StompHeaderAccessor acc = StompHeaderAccessor.create(cmd);
        if (token != null) acc.addNativeHeader("Authorization", "Bearer " + token);
        if (destination != null) acc.setDestination(destination);
        if (user != null) acc.setUser(user);
        acc.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], acc.getMessageHeaders());
    }

    @Test
    void connectRequiresValidToken() {
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, null, null, null), null)).isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, "not-a-jwt", null, null), null)).isInstanceOf(MessagingException.class);
        String mfaChallenge = jwt.issueMfaChallenge("u1");   // a challenge token is not an access token
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.CONNECT, mfaChallenge, null, null), null)).isInstanceOf(MessagingException.class);

        var msg = interceptor.preSend(frame(StompCommand.CONNECT, jwt.issueAccessToken("u1", "a@b.c", false, false), null, null), null);
        assertThat(StompHeaderAccessor.wrap(msg).getUser()).isNotNull();
        assertThat(StompHeaderAccessor.wrap(msg).getUser().getName()).isEqualTo("u1");
    }

    @Test
    void onlyOwnUserQueuesCanBeSubscribed() {
        var me = new StompPrincipal("u1");
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/user/queue/chat", me), null);
        interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/user/queue/notifications", me), null);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/queue/chat-user-u2", me), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/topic/clinic/c1", me), null))
                .isInstanceOf(MessagingException.class);
        // The channels the API copies use to talk to each other (REALTIME_BROKER=relay) are not for clients.
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/topic/simp-user-registry", me), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/topic/unresolved-user-destination", me), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/user/queue/chat", null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void clientsCannotSendOverTheSocket() {
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, null, "/app/chat", new StompPrincipal("u1")), null))
                .isInstanceOf(MessagingException.class);
    }
}
