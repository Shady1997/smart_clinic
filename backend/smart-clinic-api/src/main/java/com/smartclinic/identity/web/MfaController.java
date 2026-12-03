package com.smartclinic.identity.web;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.mfa.MfaService;
import com.smartclinic.identity.service.AuthService;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth/mfa")
public class MfaController {
    public record CodeRequest(@NotBlank @Size(max = 20) String code) {}
    public record VerifyRequest(@NotBlank String mfaToken, @NotBlank @Size(max = 20) String code) {}
    public record DisableRequest(@NotBlank String password, @NotBlank @Size(max = 20) String code) {}
    public record EnableResponse(List<String> recoveryCodes, String accessToken) {}
    public record StatusResponse(boolean enabled, int recoveryCodesRemaining) {}

    private final MfaService mfa;
    private final AuthService auth;
    private final RefreshCookies cookies;

    public MfaController(MfaService mfa, AuthService auth, RefreshCookies cookies) {
        this.mfa = mfa;
        this.auth = auth;
        this.cookies = cookies;
    }

    @GetMapping
    public ApiResponse<StatusResponse> status() {
        String userId = CurrentUser.require().userId();
        return ApiResponse.ok(new StatusResponse(mfa.isEnabled(userId), mfa.remainingRecoveryCodes(userId)));
    }

    @PostMapping("/setup")
    public ApiResponse<MfaService.SetupResponse> setup() {
        return ApiResponse.ok(mfa.beginSetup(CurrentUser.require().userId()));
    }

    /** Turns MFA on, returns recovery codes once, and upgrades the current session to MFA-verified. */
    @PostMapping("/enable")
    public ApiResponse<EnableResponse> enable(@Valid @RequestBody CodeRequest r,
                                              @CookieValue(value = RefreshCookies.NAME, required = false) String refresh) {
        String userId = CurrentUser.require().userId();
        var codes = mfa.enable(userId, r.code());
        String access = refresh == null ? null : auth.elevateSession(refresh, userId);
        return ApiResponse.ok(new EnableResponse(codes, access));
    }

    @PostMapping("/disable")
    public ApiResponse<Void> disable(@Valid @RequestBody DisableRequest r) {
        mfa.disable(CurrentUser.require().userId(), r.password(), r.code());
        return ApiResponse.ok(null);
    }

    @PostMapping("/recovery-codes")
    public ApiResponse<List<String>> regenerate(@Valid @RequestBody CodeRequest r) {
        return ApiResponse.ok(mfa.regenerateRecoveryCodes(CurrentUser.require().userId(), r.code()));
    }

    /** Public: second sign-in step. */
    @PostMapping("/verify")
    public ApiResponse<AuthController.AccessTokenResponse> verify(@Valid @RequestBody VerifyRequest r,
                                                                  @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String ua,
                                                                  HttpServletResponse res) {
        var pair = auth.verifyMfa(r.mfaToken(), r.code(), ua);
        cookies.set(res, pair.refreshToken());
        return ApiResponse.ok(new AuthController.AccessTokenResponse(pair.accessToken(), pair.expiresIn()));
    }
}
