package com.nexora.privacy;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own data. Needs a login (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/me")
public class PersonalDataController {

    /** A demo account sends no password. */
    public record DeleteAccountRequest(@Size(max = 200) String password) {
    }

    private final PersonalDataService data;

    public PersonalDataController(PersonalDataService data) {
        this.data = data;
    }

    @Operation(summary = "Download what is stored about the caller: account, lists, comparisons, follows, alerts, notifications")
    @GetMapping("/export")
    public ResponseEntity<PersonalDataService.PersonalData> export() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"nexora-my-data.json\"")
                .body(data.export());
    }

    @Operation(summary = "Delete the caller's account for good and log out everywhere; 409 while it has a role besides USER")
    @PostMapping("/deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@Valid @RequestBody DeleteAccountRequest body, HttpServletRequest request) {
        data.deleteAccount(body.password());
        HttpSession session = request.getSession(false); // other sessions end at their next request (AccountRefreshFilter)
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
