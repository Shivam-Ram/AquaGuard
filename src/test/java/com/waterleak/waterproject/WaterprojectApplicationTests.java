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
import com.waterleak.waterproject.model.LocationZone;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import org.springframework.transaction.annotation.Transactional;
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
	@Autowired
	private LocationZoneRepository zones;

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
	@Transactional
	void predefinedZoneCanBeSubmittedUsingZoneId() throws Exception {
		LocationZone zone = zones.save(new LocationZone(
				"Predefined Submission Test", "Ground", "West Washroom",
				19.2403, 73.1305, "predefined-submission-test"));

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Predefined Reporter")
						.param("zoneId", zone.getId().toString())
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "A leak in the predefined location"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locationZone.buildingName").value("Predefined Submission Test"))
				.andExpect(jsonPath("$.status").value("REPORTED"));
	}

	@Test
	@Transactional
	void customLocationIsCreatedReusedCaseInsensitivelyAndCheckedForDuplicates() throws Exception {
		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Custom Reporter")
						.param("customBuilding", "Community Garden")
						.param("customFloor", "Ground")
						.param("customZone", "North Gate Tap")
						.param("latitude", "19.241234")
						.param("longitude", "73.131234")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "A leaking tap beside the north gate"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locationZone.buildingName").value("Community Garden"))
				.andExpect(jsonPath("$.locationZone.latitude").value(19.241234))
				.andExpect(jsonPath("$.locationZone.qrCodeSlug").isNotEmpty());

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Another Reporter")
						.param("customBuilding", "community garden")
						.param("customFloor", "ground")
						.param("customZone", "north gate tap")
						.param("latitude", "19.242000")
						.param("longitude", "73.132000")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "Confirming the same leak"))
				.andExpect(status().isConflict());
		mockMvc.perform(get("/api/zones"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(7));
	}

	@Test
	@Transactional
	void customLocationUsesCampusCoordinatesWhenCoordinatesAreOmitted() throws Exception {
		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Custom Reporter")
						.param("customBuilding", "GPS Fallback Test")
						.param("customFloor", "Terrace")
						.param("customZone", "Water tank")
						.param("leakType", "OTHER")
						.param("severity", "LOW")
						.param("description", "A leak at the tank"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.locationZone.latitude").value(19.2403))
				.andExpect(jsonPath("$.locationZone.longitude").value(73.1305));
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
