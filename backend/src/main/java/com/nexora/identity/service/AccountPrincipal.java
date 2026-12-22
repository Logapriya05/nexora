package com.nexora.identity.service;

import com.nexora.identity.domain.UserAccount;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

/** The logged-in user kept in the session. Spring erases the password hash after authentication. */
public class AccountPrincipal extends User {

    private static final long serialVersionUID = 1L;

    private final long id;
    private final String displayName;
    private final int credentialsVersion;
    private final boolean guest;

    AccountPrincipal(UserAccount account) {
        super(account.getEmail(), account.getPasswordHash(), account.isActive(), true, true, true,
                AuthorityUtils.createAuthorityList(
                        account.getRoles().stream().map(role -> "ROLE_" + role.name()).toList()));
        this.id = account.getId();
        this.displayName = account.getDisplayName();
        this.credentialsVersion = account.getCredentialsVersion();
        this.guest = account.isGuest();
    }

    /** False once the password was changed after the other login. */
    public boolean hasSameCredentialsAs(AccountPrincipal other) {
        return credentialsVersion == other.credentialsVersion;
    }

    /** A demo guest: no password, deleted after a day. */
    public boolean isGuest() {
        return guest;
    }

    public long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }
}
