package com.smartclinic.common.web;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class ClientInfo {
    private ClientInfo() {}

    /** Remote IP as resolved by the forwarded-headers strategy configured in application.yml. */
    public static String ip() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            return sra.getRequest().getRemoteAddr();
        }
        return null;
    }
}
