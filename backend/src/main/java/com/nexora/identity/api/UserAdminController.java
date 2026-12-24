package com.nexora.identity.api;

import com.nexora.common.api.PageResponse;
import com.nexora.identity.domain.Role;
import com.nexora.identity.service.UserAdminService;
import com.nexora.identity.service.UserAdminService.UserAdminDto;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
public class UserAdminController {

    /** Fields left out stay as they are. USER is always kept. */
    public record UpdateUserRequest(Set<@NotNull Role> roles, Boolean active) {
    }

    private final UserAdminService users;

    public UserAdminController(UserAdminService users) {
        this.users = users;
    }

    @GetMapping
    public PageResponse<UserAdminDto> search(@RequestParam(required = false) @Size(max = 100) String query,
                                             @RequestParam(required = false) Role role,
                                             @RequestParam(defaultValue = "0") @Min(0) @Max(PageResponse.LAST_PAGE) int page,
                                             @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return users.search(query, role, page, size);
    }

    @Operation(summary = "Change roles, or disable and enable an account; 409 for your own account")
    @PatchMapping("/{userId}")
    public UserAdminDto update(@PathVariable @Min(1) long userId, @Valid @RequestBody UpdateUserRequest request) {
        return users.update(userId, request.roles(), request.active());
    }
}
