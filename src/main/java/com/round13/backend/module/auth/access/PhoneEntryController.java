package com.round13.backend.module.auth.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth/entry")
@RequiredArgsConstructor
public class PhoneEntryController {
    public record Number(@NotBlank @Size(max = 32) String phone) {}
    public record Entry(PhoneEntryService.Step step) {}
    private final PhoneEntryService service;

    @PostMapping
    public ResponseEntity<Entry> entry(@Valid @RequestBody Number request, HttpServletRequest http) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Entry(service.entry(request.phone(), http.getRemoteAddr())));
    }
}
