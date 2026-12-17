package com.smartclinic.identity.web;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.domain.UserType;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.identity.service.AuthService;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.admin.AdminGuard adminGuard;
    static final String REFRESH_COOKIE = RefreshCookies.NAME;
    private static final String PASSWORD_RULE = "Use at least 10 characters.";

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 10, max = 128, message = PASSWORD_RULE) String password,
            @NotBlank @Size(max = 120) String displayName,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$", message = "Use international format, e.g. +201001234567") String phone,
            @NotNull UserType userType,
            @Pattern(regexp = "ar|en") String preferredLanguage) {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}
    public record TokenRequest(@NotBlank String token) {}
    public record EmailRequest(@NotBlank @Email String email) {}
    public record ResetRequest(@NotBlank String token,
                               @NotBlank @Size(min = 10, max = 128, message = PASSWORD_RULE) String password) {}
    public record AccessTokenResponse(String accessToken, long expiresIn) {}
    /** mfaRequired=true means: no tokens yet, call /auth/mfa/verify with mfaToken and a code. */
    public record LoginResponse(String accessToken, Long expiresIn, boolean mfaRequired, String mfaToken) {}
    public record MeResponse(String id, String email, String displayName, String phone, UserType userType,
                             String preferredLanguage, boolean emailVerified, boolean mfaEnabled, boolean platformAdmin) {}
    public record UpdateMeRequest(@NotBlank @Size(max = 120) String displayName, @Size(max = 30) String phone,
                                  @Pattern(regexp = "ar|en") String preferredLanguage) {}
    public record RegisterResponse(String userId, boolean emailVerificationRequired) {}

    private final AuthService auth;
    private final PlatformUserRepository users;
    private final RefreshCookies cookies;

    public AuthController(AuthService auth, PlatformUserRepository users, RefreshCookies cookies) {
        this.auth = auth;
        this.users = users;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    public ApiResponse<RegisterResponse> register(@Valid @RequestBody RegisterRequest r) {
        var u = auth.register(r.email(), r.password(), r.displayName(), r.phone(), r.userType(), r.preferredLanguage());
        return ApiResponse.ok(new RegisterResponse(u.getId(), !u.isEmailVerified()));
    }

    @PostMapping("/verify-email")
    public ApiResponse<Void> verify(@Valid @RequestBody TokenRequest r) {
        auth.verifyEmail(r.token());
        return ApiResponse.ok(null);
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest r,
                                            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String ua,
                                            HttpServletResponse res) {
        var result = auth.login(r.email(), r.password(), ua);
        if (result.mfaRequired()) {
            return ApiResponse.ok(new LoginResponse(null, null, true, result.mfaChallengeToken()));
        }
        var pair = result.tokens();
        cookies.set(res, pair.refreshToken());
        return ApiResponse.ok(new LoginResponse(pair.accessToken(), pair.expiresIn(), false, null));
    }

    @PostMapping("/refresh")
    public ApiResponse<AccessTokenResponse> refresh(@CookieValue(value = REFRESH_COOKIE, required = false) String token,
                                                    @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String ua,
                                                    HttpServletResponse res) {
        try {
            var pair = auth.refresh(token, ua);
            cookies.set(res, pair.refreshToken());
            return ApiResponse.ok(new AccessTokenResponse(pair.accessToken(), pair.expiresIn()));
        } catch (BusinessException e) {
            cookies.clear(res);
            throw e;
        }
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@CookieValue(value = REFRESH_COOKIE, required = false) String token,
                                    HttpServletResponse res) {
        auth.logout(token);
        cookies.clear(res);
        return ApiResponse.ok(null);
    }

    @PostMapping("/forgot-password")
    public ApiResponse<Void> forgot(@Valid @RequestBody EmailRequest r) {
        auth.forgotPassword(r.email());
        return ApiResponse.ok(null);
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> reset(@Valid @RequestBody ResetRequest r) {
        auth.resetPassword(r.token(), r.password());
        return ApiResponse.ok(null);
    }

    @PutMapping("/me")
    public ApiResponse<MeResponse> updateMe(@Valid @RequestBody UpdateMeRequest r) {
        auth.updateProfile(CurrentUser.require().userId(), r.displayName(), r.phone(), r.preferredLanguage());
        return me();
    }

    @GetMapping("/me")
    public ApiResponse<MeResponse> me() {
        var u = users.findById(CurrentUser.require().userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        return ApiResponse.ok(new MeResponse(u.getId(), u.getEmail(), u.getDisplayName(), u.getPhone(),
                u.getUserType(), u.getPreferredLanguage(), u.isEmailVerified(), u.isMfaEnabled(), u.isPlatformAdmin() || adminGuard.isAdminEmail(u.getEmail())));
    }

}
