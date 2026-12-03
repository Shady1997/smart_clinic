package com.smartclinic.realtime;

import java.security.Principal;

/** WebSocket session principal; its name is the user id, which is what convertAndSendToUser routes on. */
public record StompPrincipal(String name) implements Principal {
    @Override public String getName() { return name; }
}
