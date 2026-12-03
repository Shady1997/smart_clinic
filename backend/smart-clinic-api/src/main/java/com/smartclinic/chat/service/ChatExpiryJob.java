package com.smartclinic.chat.service;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.stereotype.Component;

@Component
public class ChatExpiryJob implements JobHandler {
    public static final String TYPE = "CHAT_EXPIRY";
    private final ChatService chats;

    public ChatExpiryJob(ChatService chats) { this.chats = chats; }

    @Override public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) { chats.expire(job.getPayload().get("sessionId")); }
}
