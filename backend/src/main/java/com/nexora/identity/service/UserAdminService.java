package com.nexora.identity.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.PageResponse;
import com.nexora.common.api.ResourceNotFoundException;
import com.nexora.identity.domain.Role;
import com.nexora.identity.domain.UserAccount;
import com.nexora.identity.domain.UserAccountRepository;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Roles and account status, changed by administrators. Applies to open sessions at once (AccountRefreshFilter). */
@Service
public class UserAdminService {

    public record UserAdminDto(Long id, String email, String displayName, boolean active, List<String> roles,
                               Instant createdAt) {
    }

    private final UserAccountRepository accounts;
    private final CurrentUser currentUser;
    private final AuditService audit;

    public UserAdminService(UserAccountRepository accounts, CurrentUser currentUser, AuditService audit) {
        this.accounts = accounts;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /** @param query part of the email or name; empty for everyone */
    @Transactional(readOnly = true)
    public PageResponse<UserAdminDto> search(String query, Role role, int page, int size) {
        String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return PageResponse.from(accounts.search(text, role, PageRequest.of(page, size, Sort.by("email"))),
                UserAdminService::toDto);
    }

    /**
     * Null leaves a value as it is. Nobody can change their own account here, and administrators' changes take turns,
     * so there is always at least one administrator left.
     */
    @Transactional
    public UserAdminDto update(long userId, Set<Role> roles, Boolean active) {
        long actor = currentUser.requireId();
        if (userId == actor) {
            throw new ConflictException("You cannot change your own roles or status; ask another administrator");
        }
        if (!accounts.lockAdministrators().contains(actor)) {
            throw new AccessDeniedException("No longer an administrator"); // removed while this request waited
        }
        UserAccount account = accounts.findWithRolesById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (roles != null) {
            Set<Role> wanted = EnumSet.of(Role.USER); // every account keeps its own lists and alerts
            wanted.addAll(roles);
            Set<Role> before = account.getRoles();
            if (!before.equals(wanted)) {
                account.changeRoles(wanted);
                audit.record(AuditAction.USER_ROLES_CHANGED, userId,
                        Map.of("email", account.getEmail(), "before", names(before), "after", names(wanted)));
            }
        }
        if (active != null && active != account.isActive()) {
            account.setActive(active);
            audit.record(active ? AuditAction.USER_ENABLED : AuditAction.USER_DISABLED, userId, Map.of("email", account.getEmail()));
        }
        return toDto(account);
    }

    private static List<String> names(Set<Role> roles) {
        return roles.stream().sorted().map(Role::name).toList();
    }

    private static UserAdminDto toDto(UserAccount a) {
        return new UserAdminDto(a.getId(), a.getEmail(), a.getDisplayName(), a.isActive(), names(a.getRoles()), a.getCreatedAt());
    }
}
