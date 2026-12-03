package com.smartclinic.tenancy.repo;

import com.smartclinic.identity.repo.PlatformUserRepository;
import org.springframework.stereotype.Component;

/** Test helper: resolves a user id from an email. */
@Component
public class PlatformUserLookup {
    private final PlatformUserRepository users;

    public PlatformUserLookup(PlatformUserRepository users) { this.users = users; }

    public String idForEmail(String email) {
        return users.findByEmail(email.toLowerCase()).orElseThrow().getId();
    }
}
