package com.smartclinic.admin;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.identity.service.AuthUser;
import com.smartclinic.identity.service.CurrentUser;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Platform-administrator access. A user is an administrator if flagged in the database or listed in
 * PLATFORM_ADMIN_EMAILS (the flag is then stored, so their next token carries it). In production the
 * session must also be verified with two-step verification. Removing someone means clearing the flag
 * in the database and removing them from the list.
 */
@Component
public class AdminGuard {
    private final Set<String> emails;
    private final boolean requireMfa;
    private final PlatformUserRepository users;

    public AdminGuard(AppProperties props, PlatformUserRepository users) {
        var p = props.platform();
        this.emails = p == null || p.adminEmails() == null ? Set.of()
                : p.adminEmails().stream().filter(e -> e != null && !e.isBlank()).map(e -> e.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        this.requireMfa = p == null || p.requireMfa();
        this.users = users;
    }

    public AuthUser require() {
        AuthUser u = CurrentUser.require();
        boolean listed = u.email() != null && emails.contains(u.email().toLowerCase(Locale.ROOT));
        if (!u.platformAdmin() && !listed) {
            throw new BusinessException(ErrorCode.ADMIN_ONLY, "This area is for Smart Clinic platform administrators.");
        }
        if (listed && !u.platformAdmin()) {
            users.findById(u.userId()).filter(x -> !x.isPlatformAdmin()).ifPresent(x -> { x.setPlatformAdmin(true); users.save(x); });
        }
        if (requireMfa && !u.mfa()) {
            throw new BusinessException(ErrorCode.MFA_REQUIRED, "Turn on two-step verification and sign in with it to use the admin portal.");
        }
        return u;
    }

    public boolean isAdminEmail(String email) {
        return email != null && emails.contains(email.toLowerCase(Locale.ROOT));
    }
}
