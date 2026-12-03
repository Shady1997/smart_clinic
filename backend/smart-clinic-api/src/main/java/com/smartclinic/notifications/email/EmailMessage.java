package com.smartclinic.notifications.email;

public record EmailMessage(String to, String subject, String text, String html, String language) {}
