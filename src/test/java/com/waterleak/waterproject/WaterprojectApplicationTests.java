package com.waterleak.waterproject;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.mock.web.MockMultipartFile;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:aquaguard;MODE=MySQL;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"
})
class WaterprojectApplicationTests {
	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void publicZonesAndTrackingAreAvailableWithoutLogin() throws Exception {
		mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(cookie().exists("XSRF-TOKEN"));
		mockMvc.perform(get("/api/zones"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(6));
		mockMvc.perform(get("/api/reports/WTR-1001"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REPORTED"));
	}

	@Test
	void duplicateActiveReportsReturnTheExistingTrackingCode() throws Exception {
		mockMvc.perform(multipart("/api/reports").with(csrf())
						.file(new MockMultipartFile("beforeImage", "", "image/jpeg", new byte[0]))
						.param("reporterName", "New Reporter")
						.param("zoneId", "1")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "A duplicate active report"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.existingTrackingCode").value("WTR-1001"));
	}

	@Test
	void protectedDashboardRequiresAuthenticationAndAdminRole() throws Exception {
		mockMvc.perform(get("/api/admin/dashboard"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/admin/dashboard").with(
						org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("reporter").roles("REPORTER")))
				.andExpect(status().isForbidden());
	}

	@Test
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void adminCanLoadDashboard() throws Exception {
		mockMvc.perform(get("/api/admin/dashboard"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.activeLeaks").value(9));
	}
}
