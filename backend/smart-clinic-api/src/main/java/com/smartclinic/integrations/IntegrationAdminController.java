package com.smartclinic.integrations;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Clinic settings: API keys and webhooks. */
@RestController
@RequestMapping("/api/v1/integrations")
public class IntegrationAdminController {
    private final ApiKeyService keys;
    private final WebhookService webhooks;

    public IntegrationAdminController(ApiKeyService keys, WebhookService webhooks) {
        this.keys = keys;
        this.webhooks = webhooks;
    }

    @GetMapping("/api-keys")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<ApiKey>> keys() { return ApiResponse.ok(keys.list(TenantContexts.requireClinic())); }

    @PostMapping("/api-keys")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ApiKeyService.Created> createKey(@RequestBody ApiKeyService.KeyInput in) {
        return ApiResponse.ok(keys.create(TenantContexts.requireClinic(), in));
    }

    @PostMapping("/api-keys/{id}/revoke")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ApiKey> revoke(@PathVariable String id) { return ApiResponse.ok(keys.revoke(TenantContexts.requireClinic(), id)); }

    @GetMapping("/webhooks")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<WebhookEndpoint>> hooks() { return ApiResponse.ok(webhooks.list(TenantContexts.requireClinic())); }

    @PostMapping("/webhooks")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<WebhookService.CreatedHook> createHook(@RequestBody WebhookService.HookInput in) {
        return ApiResponse.ok(webhooks.create(TenantContexts.requireClinic(), in));
    }

    @PutMapping("/webhooks/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<WebhookEndpoint> updateHook(@PathVariable String id, @RequestBody WebhookService.HookInput in) {
        return ApiResponse.ok(webhooks.update(TenantContexts.requireClinic(), id, in));
    }

    @DeleteMapping("/webhooks/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Void> deleteHook(@PathVariable String id) {
        webhooks.delete(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/webhooks/{id}/test")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Void> test(@PathVariable String id) {
        webhooks.sendTest(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/webhooks/{id}/deliveries")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<WebhookDelivery>> deliveries(@PathVariable String id) {
        return ApiResponse.ok(webhooks.deliveries(TenantContexts.requireClinic(), id));
    }

    @GetMapping("/webhooks/events")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<String>> events() { return ApiResponse.ok(WebhookService.EVENTS); }
}
