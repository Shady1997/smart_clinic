package com.smartclinic.tasks;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
public class StaffTaskController {
    public record DoneRequest(boolean done, String note) {}
    private final StaffTaskService tasks;

    public StaffTaskController(StaffTaskService tasks) { this.tasks = tasks; }

    @GetMapping
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<StaffTask>> list(@RequestParam(defaultValue = "mine") String scope, @RequestParam(required = false) String patientId) {
        return ApiResponse.ok(tasks.list(TenantContexts.requireClinic(), scope, patientId));
    }

    @GetMapping("/counts")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<StaffTaskService.Counts> counts() { return ApiResponse.ok(tasks.counts(TenantContexts.requireClinic())); }

    @PostMapping
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<StaffTask> create(@RequestBody StaffTaskService.TaskInput in) { return ApiResponse.ok(tasks.create(TenantContexts.requireClinic(), in)); }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<StaffTask> update(@PathVariable String id, @RequestBody StaffTaskService.TaskInput in) {
        return ApiResponse.ok(tasks.update(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/{id}/done")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<StaffTask> done(@PathVariable String id, @RequestBody DoneRequest r) {
        return ApiResponse.ok(tasks.complete(TenantContexts.requireClinic(), id, r.done(), r.note()));
    }

    @PostMapping("/{id}/cancel")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<StaffTask> cancel(@PathVariable String id) { return ApiResponse.ok(tasks.cancel(TenantContexts.requireClinic(), id)); }
}
