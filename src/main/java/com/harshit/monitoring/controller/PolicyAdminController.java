package com.harshit.monitoring.controller;

import com.harshit.monitoring.service.PolicyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/policies")
public class PolicyAdminController {
    public record PolicyInput(@Min(1) int maxRequests, @Min(1) @Max(86400) int windowSeconds) {}
    private final PolicyService service;
    public PolicyAdminController(PolicyService service) { this.service=service; }
    @GetMapping public Map<String,PolicyService.PolicyView> list() { return service.overrides(); }
    @GetMapping("/history") public List<PolicyService.AuditView> history() { return service.history(); }
    @PutMapping public PolicyService.PolicyView put(@RequestParam String path,@Valid @RequestBody PolicyInput input,Principal admin) {
        return service.put(path,input.maxRequests(),input.windowSeconds(),admin.getName());
    }
    @DeleteMapping public ResponseEntity<Void> delete(@RequestParam String path,Principal admin) {
        service.delete(path,admin.getName()); return ResponseEntity.noContent().build();
    }
    @PostMapping("/rollback/{id}") public ResponseEntity<Void> rollback(@PathVariable long id,Principal admin) {
        service.rollback(id,admin.getName()); return ResponseEntity.noContent().build();
    }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String,String> invalid(IllegalArgumentException error) { return Map.of("error",error.getMessage()); }
}
