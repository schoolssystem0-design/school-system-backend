package com.tirvextech.sms.fees;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tirvextech.sms.shared.messaging.DevOutbox;
import com.tirvextech.sms.shared.security.Permissions;
import com.tirvextech.sms.support.ApiClient;
import com.tirvextech.sms.support.IntegrationTest;
import com.tirvextech.sms.support.TestData;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Monthly bills made when fees are first opened in a month (off unless the school switches it on). */
@AutoConfigureMockMvc
class FeeAutoBillsIT extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	DevOutbox outbox;

	@Test
	void billsTheMonthOnceAndOnlyWhenSwitchedOn() throws Exception {
		var school = TestData.school("AUTO");
		TestData.admin(school, "admin", "admin-password-1");
		TestData.userWithPermissions(school, "clerk", "clerk-password-1", Permissions.FEES_VIEW,
				Permissions.FEES_PAYMENT_ADD);
		long yearId = TestData.yearAroundToday(school, true);
		long classId = TestData.schoolClass(school, "Class 5", 5);
		long sectionId = TestData.section(school, classId, "A");
		ApiClient admin = new ApiClient(mvc);
		admin.login(school.code(), "admin", "admin-password-1").andExpect(status().isOk());
		ApiClient clerk = new ApiClient(mvc);
		clerk.login(school.code(), "clerk", "clerk-password-1").andExpect(status().isOk());
		long tuition = head(admin, "Tuition fee", "MONTHLY");
		long once = head(admin, "Admission fee", "ONE_TIME");
		head(admin, "Exam fee", "PER_TERM");
		amount(admin, yearId, classId, tuition, "3500");
		amount(admin, yearId, classId, once, "5000");
		admin.post("/api/v1/students", """
				{"student":{"name":"Ali","gender":"MALE"},"newFamily":{"fatherName":"Akram"},"sectionId":%d,
				 "admissionDate":"%s"}""".formatted(sectionId, LocalDate.now(ZoneId.of("Asia/Karachi"))))
			.andExpect(status().isCreated());

		ensure(clerk).andExpect(status().isOk()).andExpect(jsonPath("$.billsCreated").value(0));

		admin.stepUp(outbox);
		admin.put("/api/v1/settings/fees.auto_monthly_bills", "{\"value\":true,\"reason\":\"test\"}")
			.andExpect(status().isOk());
		ensure(clerk).andExpect(status().isOk())
			.andExpect(jsonPath("$.billsCreated").value(1))
			// only the monthly fee: not the one-time or per-term ones
			.andExpect(jsonPath("$.totalBilled").value("3500.00"));
		ensure(clerk).andExpect(status().isOk()).andExpect(jsonPath("$.billsCreated").value(0));
		// a child admitted later in the month is still billed
		admin.post("/api/v1/students", """
				{"student":{"name":"Sara","gender":"FEMALE"},"newFamily":{"fatherName":"Bashir"},"sectionId":%d,
				 "admissionDate":"%s"}""".formatted(sectionId, LocalDate.now(ZoneId.of("Asia/Karachi"))))
			.andExpect(status().isCreated());
		ensure(clerk).andExpect(status().isOk()).andExpect(jsonPath("$.billsCreated").value(1));

		admin.postWithKey("/api/v1/fees/bill-runs", "{\"headIds\":[" + tuition + "]}", UUID.randomUUID().toString())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.billsCreated").value(0))
			.andExpect(jsonPath("$.alreadyBilled").value(2));
	}

	private ResultActions ensure(ApiClient client) throws Exception {
		return client.post("/api/v1/fees/monthly-bills", "{}");
	}

	private long head(ApiClient admin, String name, String frequency) throws Exception {
		var r = admin.post("/api/v1/fees/heads", """
				{"name":"%s","frequency":"%s","refundable":false}""".formatted(name, frequency))
			.andExpect(status().isCreated());
		return ((Number) ApiClient.json(r, "$.id")).longValue();
	}

	private void amount(ApiClient admin, long yearId, long classId, long headId, String amount) throws Exception {
		admin.put("/api/v1/fees/years/" + yearId + "/class-amounts", """
				[{"classId":%d,"feeHeadId":%d,"amount":"%s"}]""".formatted(classId, headId, amount))
			.andExpect(status().isOk());
	}
}
