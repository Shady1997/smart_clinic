package com.smartclinic.cashdesk;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/cash")
public class CashController {
    public record VoidRequest(String reason) {}
    public record CloseRequest(LocalDate date, long countedCashMinor, String note) {}

    private final CashService cash;

    public CashController(CashService cash) { this.cash = cash; }

    @GetMapping("/day")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<CashService.DayView> day(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(cash.day(TenantContexts.require(), date));
    }

    @PostMapping("/entries")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<CashEntry> record(@RequestBody CashService.EntryInput in) {
        return ApiResponse.ok(cash.record(TenantContexts.require(), in));
    }

    @PostMapping("/entries/{id}/void")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<CashEntry> voidEntry(@PathVariable String id, @RequestBody VoidRequest r) {
        return ApiResponse.ok(cash.voidEntry(TenantContexts.require(), id, r.reason()));
    }

    @GetMapping("/entries/{id}/receipt")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<CashService.Receipt> receipt(@PathVariable String id) {
        return ApiResponse.ok(cash.receipt(TenantContexts.require(), id));
    }

    @PostMapping("/close")
    @RequiresPermission(Permission.CASH_MANAGE)
    public ApiResponse<DayClose> close(@RequestBody CloseRequest r) {
        return ApiResponse.ok(cash.close(TenantContexts.require(), r.date(), r.countedCashMinor(), r.note()));
    }

    /** Which of these appointments were already paid at the desk (appointmentId → receipt number). */
    @GetMapping("/paid-appointments")
    @RequiresPermission(Permission.CASH_VIEW)
    public ApiResponse<Map<String, Long>> paid(@RequestParam List<String> ids) {
        return ApiResponse.ok(cash.paidAppointments(TenantContexts.require(), ids));
    }
}
