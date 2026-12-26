-- Super admin "forgot password": hash of the one emailed reset token that is still usable, and when it stops working.
ALTER TABLE platform_user ADD COLUMN reset_token_hash VARCHAR(64);
ALTER TABLE platform_user ADD COLUMN reset_expires_at TIMESTAMPTZ;
