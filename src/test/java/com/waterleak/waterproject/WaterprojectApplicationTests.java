package com.waterleak.waterproject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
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
import com.waterleak.waterproject.model.LeakReport;
import com.waterleak.waterproject.model.LeakStatus;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import com.waterleak.waterproject.repository.LeakReportRepository;
import com.waterleak.waterproject.service.ImageStorageService;
import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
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
	@Autowired
	private LeakReportRepository reports;
	@Autowired
	private ImageStorageService imageStorage;

	@Test
	void contextLoads() {
	}

	@Test
	@Order(1)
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

	@Test
	@Transactional
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void adminCanApprovePendingProofAndRecordWaterSavings() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		report.setStatus(LeakStatus.PENDING_VERIFICATION);
		report.setAfterImageUrl("/uploads/test-proof.png");

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/approve")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":\"Seal checked and repair verified.\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RESOLVED"))
				.andExpect(jsonPath("$.reviewNote").value("Seal checked and repair verified."))
				.andExpect(jsonPath("$.resolvedAt").isNotEmpty())
				.andExpect(jsonPath("$.totalLitersSaved").value(org.hamcrest.Matchers.greaterThan(0.0)));
	}

	@Test
	@Transactional
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void adminCanApproveAnActiveTicketWithProofOutsidePendingVerification() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		report.setStatus(LeakStatus.IN_PROGRESS);
		report.setAfterImageUrl("/uploads/test-proof.png");

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/approve")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":null}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RESOLVED"));
	}

	@Test
	@Transactional
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void adminCanRequestRedoAndTechnicianQueueIncludesReviewNoteFirst() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		report.setStatus(LeakStatus.PENDING_VERIFICATION);
		report.setAfterImageUrl("/uploads/test-proof.png");

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/redo")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":\"Pipe joint still dripping, please re-seal.\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REDO_REQUIRED"))
				.andExpect(jsonPath("$.reviewNote").value("Pipe joint still dripping, please re-seal."));

		mockMvc.perform(get("/api/technician/reports").with(
						org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
								.user("liam@aquaguard.local").roles("TECHNICIAN")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].trackingCode").value("WTR-1003"))
				.andExpect(jsonPath("$[0].status").value("REDO_REQUIRED"))
				.andExpect(jsonPath("$[0].reviewNote").value("Pipe joint still dripping, please re-seal."));
	}

	@Test
	@Transactional
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void adminCanRequestRedoForAnActiveTicketWithProofOutsidePendingVerification() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		report.setStatus(LeakStatus.IN_PROGRESS);
		report.setAfterImageUrl("/uploads/test-proof.png");

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/redo")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":\"Please re-seal the joint.\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REDO_REQUIRED"))
				.andExpect(jsonPath("$.reviewNote").value("Please re-seal the joint."));
	}

	@Test
	@Transactional
	@WithMockUser(username = "admin@aquaguard.local", roles = "ADMIN")
	void resolvedTicketsCannotBeApprovedOrReturnedForRedo() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1004").orElseThrow();
		report.setStatus(LeakStatus.RESOLVED);
		report.setAfterImageUrl("/uploads/test-proof.png");

		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/approve")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":null}"))
				.andExpect(status().isConflict());
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/" + report.getId() + "/redo")
						.with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":\"Please re-check.\"}"))
				.andExpect(status().isConflict());
	}

	@Test
	void adminReviewEndpointsRequireCsrf() throws Exception {
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.post("/api/admin/reports/1/redo")
						.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
								.user("admin@aquaguard.local").roles("ADMIN"))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"reviewNote\":\"Please inspect the repair.\"}"))
				.andExpect(status().isForbidden());
	}

	@Test
	@Transactional
	void technicianProofUploadEntersPendingVerification() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		MockMultipartFile proof = new MockMultipartFile("afterImage", "repair.jpg", "image/jpeg",
				new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff});
		MvcResult result = mockMvc.perform(multipart("/api/technician/reports/" + report.getId() + "/resolve")
						.file(proof)
						.with(csrf())
						.with(user("liam@aquaguard.local").roles("TECHNICIAN")))
				.andReturn();
		String imageUrl = JsonPath.read(result.getResponse().getContentAsString(), "$.afterImageUrl");
		Path storedProof = imageStorage.getUploadDirectory().resolve(imageUrl.substring("/uploads/".length()));
		try {
			status().isOk().match(result);
			jsonPath("$.status").value("PENDING_VERIFICATION").match(result);
			jsonPath("$.afterImageUrl").isNotEmpty().match(result);
		} finally {
			Files.deleteIfExists(storedProof);
		}
	}
}
