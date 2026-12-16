package com.harshit.monitoring.controller;

import com.harshit.monitoring.service.ConsumerKeyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/consumer-keys")
public class ConsumerKeyController {
    public record CreateRequest(@NotBlank @Size(max=100) String label) {}
    private final ConsumerKeyService service;
    public ConsumerKeyController(ConsumerKeyService service) { this.service=service; }
    @GetMapping public List<ConsumerKeyService.KeyView> list() { return service.list(); }
    @PostMapping public ResponseEntity<ConsumerKeyService.CreatedKey> create(@Valid @RequestBody CreateRequest request) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(service.create(request.label()));
    }
    @DeleteMapping("/{id}") public ResponseEntity<Void> revoke(@PathVariable long id) {
        return service.revoke(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }
}
