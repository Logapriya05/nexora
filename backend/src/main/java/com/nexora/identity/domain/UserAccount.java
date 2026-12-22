package com.nexora.identity.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

@Entity
@Table(name = "users")
public class UserAccount {

    public enum Status { ACTIVE, DISABLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String displayName;

    private String passwordHash;

    private int credentialsVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Null for normal accounts; a demo guest is deleted after this time. */
    @Column(updatable = false)
    private Instant guestUntil;

    @ElementCollection
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false)
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = EnumSet.noneOf(Role.class);

    protected UserAccount() {
    }

    /** A self-registered account: always USER only. Higher roles are never taken from a request. */
    public UserAccount(String email, String displayName, String passwordHash, Instant createdAt) {
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
        this.roles.add(Role.USER);
    }

    /** A guest of the demo. The hash is no BCrypt value, so no password ever matches. */
    public static UserAccount guest(String email, String displayName, Instant createdAt, Instant guestUntil) {
        UserAccount account = new UserAccount(email, displayName, "!", createdAt);
        account.guestUntil = guestUntil;
        return account;
    }

    /** Sessions opened with the old password end (AccountRefreshFilter). */
    public void changePassword(String newHash) {
        this.passwordHash = newHash;
        this.credentialsVersion++;
    }

    public int getCredentialsVersion() {
        return credentialsVersion;
    }

    public void rename(String newDisplayName) {
        this.displayName = newDisplayName;
    }

    public void changePasswordHash(String newHash) {
        this.passwordHash = newHash;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isActive() {
        return status == Status.ACTIVE;
    }

    public boolean isGuest() {
        return guestUntil != null;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setActive(boolean active) {
        this.status = active ? Status.ACTIVE : Status.DISABLED;
    }

    public void changeRoles(Set<Role> wanted) {
        roles.retainAll(wanted);
        roles.addAll(wanted);
    }

    public Set<Role> getRoles() {
        return Set.copyOf(roles);
    }
}
