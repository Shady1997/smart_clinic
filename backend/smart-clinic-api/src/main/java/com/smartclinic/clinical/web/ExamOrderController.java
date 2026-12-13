package com.smartclinic.clinical.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.service.ExamOrderService;
import com.smartclinic.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ExamOrderController {
    public record OrderRequest(@NotNull ExamOrder.Category category, @NotBlank @Size(max = 200) String testName,
                               ExamOrder.Priority priority, @Size(max = 1000) String clinicalIndication,
                               @Size(max = 1000) String instructions) {}
    public record ResultRequest(@Size(max = 5000) String resultSummary, Boolean abnormal, List<com.smartclinic.clinical.domain.ExamOrder.ResultValue> values) {}
    public record CancelRequest(@NotBlank @Size(max = 500) String reason) {}

    private final ExamOrderService orders;

    public ExamOrderController(ExamOrderService orders) { this.orders = orders; }

    @PostMapping("/visits/{visitId}/orders")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<ExamOrder> place(@PathVariable String visitId, @Valid @RequestBody OrderRequest r) {
        return ApiResponse.ok(orders.place(TenantContexts.requireClinic(), visitId, new ExamOrderService.OrderInput(
                r.category(), r.testName(), r.priority(), r.clinicalIndication(), r.instructions())));
    }

    @GetMapping("/visits/{visitId}/orders")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<ExamOrder>> forVisit(@PathVariable String visitId) {
        return ApiResponse.ok(orders.forVisit(TenantContexts.requireClinic(), visitId));
    }

    @GetMapping("/patients/{patientId}/orders")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<ExamOrder>> forPatient(@PathVariable String patientId) {
        return ApiResponse.ok(orders.forPatient(TenantContexts.requireClinic(), patientId));
    }

    /** The clinic's lab/imaging worklist: open orders, or results of the last 30 days. */
    @GetMapping("/orders")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<ExamOrderService.WorklistRow>> worklist(@RequestParam(defaultValue = "false") boolean resulted) {
        return ApiResponse.ok(orders.worklist(TenantContexts.requireClinic(), resulted));
    }

    @PostMapping("/orders/{orderId}/result")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<ExamOrder> result(@PathVariable String orderId, @Valid @RequestBody ResultRequest r) {
        return ApiResponse.ok(orders.recordResult(TenantContexts.requireClinic(), orderId, r.resultSummary(), r.abnormal(), r.values()));
    }

    @PostMapping("/orders/{orderId}/cancel")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<ExamOrder> cancel(@PathVariable String orderId, @Valid @RequestBody CancelRequest r) {
        return ApiResponse.ok(orders.cancel(TenantContexts.requireClinic(), orderId, r.reason()));
    }
}
