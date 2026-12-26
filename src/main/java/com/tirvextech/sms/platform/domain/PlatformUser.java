package com.tirvextech.sms.platform.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;

/** The super admin (system owner). Platform-level: not tied to any school. TOTP is mandatory. */
@Entity
@Table(name = "platform_user")
public class PlatformUser {

	public static final int MAX_FAILED_ATTEMPTS = 5;

	public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 254)
	private String email;

	@Column(nullable = false, length = 200)
	private String name;

	@Column(name = "password_hash", nullable = false, length = 200)
	private String passwordHash;

	@Column(name = "totp_secret", length = 200)
	private String totpSecret;

	@Column(nullable = false, length = 20)
	private String status = "ACTIVE";

	@Column(name = "failed_attempts", nullable = false)
	private int failedAttempts;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "last_login_at")
	private Instant lastLoginAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt = Instant.now();

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt = Instant.now();

	@Column(name = "reset_token_hash", length = 64)
	private String resetTokenHash;

	@Column(name = "reset_expires_at")
	private Instant resetExpiresAt;

	@Version
	private long version;

	protected PlatformUser() {
	}

	public PlatformUser(String email, String name, String passwordHash) {
		this.email = email;
		this.name = name;
		this.passwordHash = passwordHash;
	}

	public boolean isActive() {
		return "ACTIVE".equals(status);
	}

	public boolean isLocked(Instant now) {
		return lockedUntil != null && lockedUntil.isAfter(now);
	}

	public void recordFailure(Instant now) {
		failedAttempts++;
		if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
			lockedUntil = now.plus(LOCK_DURATION);
			failedAttempts = 0;
		}
		updatedAt = now;
	}

	public void recordSuccess(Instant now) {
		failedAttempts = 0;
		lockedUntil = null;
		lastLoginAt = now;
		updatedAt = now;
	}

	public void enrollTotp(String secret, Instant now) {
		totpSecret = secret;
		updatedAt = now;
	}

	/** Staging recovery only: apply bootstrap password and clear lockout; keeps an enrolled authenticator if present. */
	public void applyBootstrapPassword(String newPasswordHash, Instant now) {
		passwordHash = newPasswordHash;
		failedAttempts = 0;
		lockedUntil = null;
		updatedAt = now;
	}

	/** A newer link replaces the earlier one. */
	public void startPasswordReset(String tokenHash, Instant expiresAt) {
		resetTokenHash = tokenHash;
		resetExpiresAt = expiresAt;
	}

	public boolean canReset(Instant now) {
		return isActive() && resetExpiresAt != null && resetExpiresAt.isAfter(now);
	}

	/** Sets the new password, uses up the link and lifts any lockout. The second sign-in step stays as it was. */
	public void resetPassword(String newPasswordHash, Instant now) {
		passwordHash = newPasswordHash;
		resetTokenHash = null;
		resetExpiresAt = null;
		failedAttempts = 0;
		lockedUntil = null;
		updatedAt = now;
	}

	public Long getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getName() {
		return name;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public String getTotpSecret() {
		return totpSecret;
	}
}
