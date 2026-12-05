package com.smartclinic.notifications.whatsapp;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WhatsAppConfig {
    @Bean
    WhatsAppSender whatsAppSender(WhatsAppProperties props) {
        return props.cloud() ? new CloudApiWhatsAppSender(props) : new LogWhatsAppSender();
    }
}
