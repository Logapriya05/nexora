package com.nexora.identity.service;

import com.nexora.audit.service.AuditActor;
import com.nexora.identity.domain.UserAccount;
import com.nexora.identity.domain.UserAccountRepository;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class AuditActorAdapter implements AuditActor {

    private final CurrentUser currentUser;
    private final UserAccountRepository accounts;

    AuditActorAdapter(CurrentUser currentUser, UserAccountRepository accounts) {
        this.currentUser = currentUser;
        this.accounts = accounts;
    }

    @Override
    public long requireId() {
        return currentUser.requireId();
    }

    @Override
    public Map<Long, String> emails(Collection<Long> ids) {
        return accounts.findAllById(ids).stream().collect(Collectors.toMap(UserAccount::getId, UserAccount::getEmail));
    }
}
