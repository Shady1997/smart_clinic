package com.smartclinic.realtime;

import com.smartclinic.config.AppProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over WebSocket at /ws. One API copy: in-memory broker. Several copies (Kubernetes): set
 * REALTIME_BROKER=relay and every copy relays through RabbitMQ's STOMP plugin, so a push made by one copy
 * reaches a user connected to another. User sessions are shared between copies through the broker
 * (user registry broadcast), and a push for a user that this copy doesn't know is re-broadcast to the others.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final RealtimeAuthInterceptor auth;
    private final AppProperties props;
    private final RealtimeProperties realtime;

    public WebSocketConfig(RealtimeAuthInterceptor auth, AppProperties props, RealtimeProperties realtime) {
        this.auth = auth;
        this.props = props;
        this.realtime = realtime;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(props.security().allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        if (realtime != null && realtime.relay()) {
            var relay = registry.enableStompBrokerRelay("/queue", "/topic")
                    .setRelayHost(realtime.relayHost())
                    .setRelayPort(realtime.relayPort() > 0 ? realtime.relayPort() : 61613)
                    .setClientLogin(realtime.relayLogin()).setClientPasscode(realtime.relayPasscode())
                    .setSystemLogin(realtime.relayLogin()).setSystemPasscode(realtime.relayPasscode())
                    .setSystemHeartbeatSendInterval(10_000).setSystemHeartbeatReceiveInterval(10_000);
            if (realtime.relayVirtualHost() != null && !realtime.relayVirtualHost().isBlank()) {
                relay.setVirtualHost(realtime.relayVirtualHost());
            }
            // Copies of the API tell each other which users are connected where, and hand over pushes for
            // users they don't have. Clients can't subscribe to these (RealtimeAuthInterceptor allows /user/queue/** only).
            registry.setUserRegistryBroadcast("/topic/simp-user-registry");
            registry.setUserDestinationBroadcast("/topic/unresolved-user-destination");
        } else {
            registry.enableSimpleBroker("/queue").setHeartbeatValue(new long[]{20_000, 20_000})
                    .setTaskScheduler(new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler() {{
                        setPoolSize(1); setThreadNamePrefix("ws-heartbeat-"); initialize();
                    }});
        }
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(auth);
    }
}
