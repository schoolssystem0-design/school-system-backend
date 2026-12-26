package com.tirvextech.sms.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tirvextech.sms.shared.messaging.DevOutbox;
import com.tirvextech.sms.support.ApiClient;
import com.tirvextech.sms.support.IntegrationTest;
import com.tirvextech.sms.support.TestData;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Super admin sign-in with a one-time email code (production default). */
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.platform.second-factor=email")
class PlatformEmailSignInIT extends IntegrationTest {

	private static final Pattern SIGN_IN_CODE = Pattern.compile("Your sign-in code is:\\s*(\\d{6})");

	@Autowired
	MockMvc mvc;

	@Autowired
	DevOutbox outbox;

	@Test
	void passwordThenEmailCode() throws Exception {
		String email = "owner-" + UUID.randomUUID().toString().substring(0, 8) + "@platform.test";
		TestData.superAdmin(email, "owner-password-1", null);
		outbox.clear();
		ApiClient client = new ApiClient(mvc);
		client.platformLoginStep1(email, "owner-password-1").andExpect(status().isUnauthorized());
		String code = latestSignInCode();
		client.platformLogin(email, "owner-password-1", code).andExpect(status().isOk());
		client.get("/api/v1/platform/auth/me").andExpect(status().isOk());

		client.forgetCookies();
		outbox.clear();
		client.platformLoginStep1(email, "owner-password-1").andExpect(status().isUnauthorized());
		String second = latestSignInCode();
		client.platformLogin(email, "wrong-password", second).andExpect(status().isUnauthorized());
		client.platformLogin(email, "owner-password-1", second).andExpect(status().isOk());
	}

	@Test
	void forgottenPasswordIsResetThroughAnEmailedLink() throws Exception {
		String email = "owner-" + UUID.randomUUID().toString().substring(0, 8) + "@platform.test";
		String secret = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";
		TestData.superAdmin(email, "owner-password-1", secret);
		ApiClient signedIn = new ApiClient(mvc);
		signedIn.platformLogin(email, "owner-password-1", secret).andExpect(status().isOk());
		outbox.clear();
		ApiClient client = new ApiClient(mvc);
		client.post("/api/v1/platform/auth/password-reset/request", "{\"email\":\"nobody@platform.test\"}")
			.andExpect(status().isAccepted());
		assertThat(outbox.entries()).isEmpty();

		client.post("/api/v1/platform/auth/password-reset/request", "{\"email\":\"" + email + "\"}")
			.andExpect(status().isAccepted());
		var link = Pattern.compile("/platform/reset-password\\?token=([\\w-]+)")
			.matcher(outbox.entries().iterator().next().message().body());
		assertThat(link.find()).isTrue();
		String confirm = "{\"token\":\"" + link.group(1) + "\",\"newPassword\":\"a-brand-new-phrase\"}";
		client.post("/api/v1/platform/auth/password-reset/confirm", confirm).andExpect(status().isNoContent());
		client.post("/api/v1/platform/auth/password-reset/confirm", confirm).andExpect(status().is(422));

		// The session opened with the old password is gone; only the new password works.
		signedIn.get("/api/v1/platform/auth/me").andExpect(status().isUnauthorized());
		client.platformLoginStep1(email, "owner-password-1").andExpect(status().isUnauthorized());
		client.platformLogin(email, "a-brand-new-phrase", secret).andExpect(status().isOk());
	}

	private String latestSignInCode() {
		for (var entry : outbox.entries()) {
			var matcher = SIGN_IN_CODE.matcher(entry.message().body());
			if (matcher.find()) {
				return matcher.group(1);
			}
		}
		throw new IllegalStateException("No platform sign-in code in the dev outbox");
	}
}