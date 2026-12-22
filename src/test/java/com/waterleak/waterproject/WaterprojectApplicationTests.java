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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.mock.web.MockMultipartFile;
import java.math.BigDecimal;
import com.waterleak.waterproject.model.LocationZone;
import com.waterleak.waterproject.model.LeakReport;
import com.waterleak.waterproject.model.LeakSeverity;
import com.waterleak.waterproject.model.LeakStatus;
import com.waterleak.waterproject.model.LeakType;
import com.waterleak.waterproject.model.UserAccount;
import com.waterleak.waterproject.model.UserRole;
import com.waterleak.waterproject.controller.ApiExceptionHandler;
import com.waterleak.waterproject.controller.TechnicianController;
import com.waterleak.waterproject.repository.LocationZoneRepository;
import com.waterleak.waterproject.repository.LeakReportRepository;
import com.waterleak.waterproject.repository.UserAccountRepository;
import com.waterleak.waterproject.service.ImageStorageService;
import org.springframework.web.server.ResponseStatusException;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.temporal.ChronoUnit;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.web.servlet.MvcResult;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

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
	private UserAccountRepository users;
	@Autowired
	private ImageStorageService imageStorage;

	@Test
	void contextLoads() {
	}

	@Test
	void unexpectedApiErrorsExposeMessageAndMissingTechnicianAuthenticationIsRejected() {
		var errorResponse = new ApiExceptionHandler()
				.unexpectedException(new IllegalStateException("Proof storage failed."));
		assertEquals(500, errorResponse.getStatusCode().value());
		assertEquals("Proof storage failed.", errorResponse.getBody().get("message"));

		var authenticationError = assertThrows(ResponseStatusException.class,
				() -> new TechnicianController(null).assignedReports(null));
		assertEquals(401, authenticationError.getStatusCode().value());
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
	@Transactional
	void duplicateActiveReportsReturnTheExistingTrackingCode() throws Exception {
		mockMvc.perform(get("/api/reports/duplicates")
						.param("zoneId", "1")
						.param("leakType", "DRIPPING_TAP"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.activeTicket.trackingCode").value("WTR-1001"));

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.file(new MockMultipartFile("beforeImage", "", "image/jpeg", new byte[0]))
						.param("reporterName", "New Reporter")
						.param("zoneId", "1")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "A duplicate active report"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.trackingCode").value("WTR-1001"))
				.andExpect(jsonPath("$.mergedIntoExisting").value(true))
				.andExpect(jsonPath("$.supporters").value(1));
	}

	@Test
	@Transactional
	void predefinedZoneCanBeSubmittedUsingZoneId() throws Exception {
		LocationZone zone = zones.save(new LocationZone(
				"Predefined Submission Test", "Ground", "West Washroom",
				19.2503, 73.1405, "predefined-submission-test"));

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
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.trackingCode").isNotEmpty())
				.andExpect(jsonPath("$.mergedIntoExisting").value(true))
				.andExpect(jsonPath("$.supporters").value(1));
		mockMvc.perform(get("/api/zones"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(7));
	}

	@Test
	@Transactional
	void fiveSameLocationReportsMergeAndEscalateSeverity() throws Exception {
		long originalReportCount = reports.count();
		String trackingCode = null;
		String beforeImageUrl = null;
		for (int index = 0; index < 5; index++) {
			var request = multipart("/api/reports").with(csrf())
					.param("reporterName", "Priority Reporter " + index)
					.param("customBuilding", "Priority Test Block")
					.param("customFloor", index == 0 ? "3rd Floor" : "3rd")
					.param("customZone", "West service sink")
					.param("latitude", "19.245000")
					.param("longitude", "73.135000")
					.param("leakType", "DRIPPING_TAP")
					.param("severity", "LOW")
					.param("description", "Persistent drip in priority test location");
			if (index == 1) {
				request.file(new MockMultipartFile("beforeImage", "reported.jpg", "image/jpeg",
						new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff}));
			}

			MvcResult result = mockMvc.perform(request)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.mergedIntoExisting").value(index > 0))
					.andReturn();
			String response = result.getResponse().getContentAsString();
			String resultCode = JsonPath.read(response, "$.trackingCode");
			if (trackingCode == null) trackingCode = resultCode;
			assertEquals(trackingCode, resultCode);
			assertEquals(index, ((Number) JsonPath.read(response, "$.supporters")).intValue());
			if (index == 3) assertEquals("HIGH", JsonPath.read(response, "$.severity"));
			if (index == 4) {
				assertEquals("CRITICAL", JsonPath.read(response, "$.severity"));
				beforeImageUrl = JsonPath.read(response, "$.beforeImageUrl");
			}
		}

		LeakReport merged = reports.findByTrackingCodeIgnoreCase(trackingCode).orElseThrow();
		assertEquals(originalReportCount + 1, reports.count());
		assertEquals(4, merged.getUpvoteCount());
		assertEquals(LeakSeverity.CRITICAL, merged.getSeverity());
		assertEquals(1, zones.findAll().stream()
				.filter(zone -> zone.getBuildingName().equals("Priority Test Block")).count());
		assertTrue(beforeImageUrl != null && !beforeImageUrl.isBlank());
		Path storedPhoto = imageStorage.getUploadDirectory()
				.resolve(beforeImageUrl.substring("/uploads/".length()));
		Files.deleteIfExists(storedPhoto);
	}

	@Test
	@Transactional
	void nearbyCoordinatesMergeSameLeakTypeAcrossDifferentZoneNames() throws Exception {
		LocationZone zone = zones.save(new LocationZone(
				"Pipe Test Block", "Ground", "Rear washroom", 19.260000, 73.150000, "pipe-test-block"));
		String trackingCode = "WTR-GEO-TEST";
		reports.save(new LeakReport(trackingCode, "Original Reporter", zone, LeakType.DRIPPING_TAP,
				LeakSeverity.LOW, 3, "Drip at the rear washroom.", null, LeakStatus.REPORTED,
				0, null, java.time.Instant.now(), null, java.math.BigDecimal.ZERO));

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Nearby Reporter")
						.param("customBuilding", "Nearby Test Block")
						.param("customFloor", "Ground")
						.param("customZone", "Utility alcove")
						.param("latitude", "19.260050")
						.param("longitude", "73.150000")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "A drip a few metres from the existing report"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.trackingCode").value(trackingCode))
				.andExpect(jsonPath("$.mergedIntoExisting").value(true))
				.andExpect(jsonPath("$.supporters").value(1));
		assertEquals(0, zones.findAll().stream()
				.filter(location -> location.getBuildingName().equals("Nearby Test Block")).count());
	}

	@Test
	@Transactional
	void recentlyResolvedLocationRequiresConfirmationBeforeNewReport() throws Exception {
		MvcResult submitted = mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Recent Closure Reporter")
						.param("customBuilding", "Recent Closure Block")
						.param("customFloor", "Ground")
						.param("customZone", "North tap")
						.param("latitude", "19.246000")
						.param("longitude", "73.136000")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "First report before recent resolution"))
				.andExpect(status().isOk())
				.andReturn();
		String trackingCode = JsonPath.read(submitted.getResponse().getContentAsString(), "$.trackingCode");
		LeakReport resolved = reports.findByTrackingCodeIgnoreCase(trackingCode).orElseThrow();
		resolved.setStatus(LeakStatus.RESOLVED);
		resolved.setResolvedAt(java.time.Instant.now());

		mockMvc.perform(get("/api/reports/duplicates")
						.param("customBuilding", "Recent Closure Block")
						.param("customFloor", "Ground Floor")
						.param("customZone", "North tap")
						.param("latitude", "19.246000")
						.param("longitude", "73.136000")
						.param("leakType", "DRIPPING_TAP"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.recentlyResolvedTicket.trackingCode").value(trackingCode));

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Repeat Reporter")
						.param("customBuilding", "Recent Closure Block")
						.param("customFloor", "Ground Floor")
						.param("customZone", "North tap")
						.param("latitude", "19.246000")
						.param("longitude", "73.136000")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "Leak may have returned"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.recentlyResolvedTicket.trackingCode").value(trackingCode));

		mockMvc.perform(multipart("/api/reports").with(csrf())
						.param("reporterName", "Repeat Reporter")
						.param("customBuilding", "Recent Closure Block")
						.param("customFloor", "Ground Floor")
						.param("customZone", "North tap")
						.param("latitude", "19.246000")
						.param("longitude", "73.136000")
						.param("leakType", "DRIPPING_TAP")
						.param("severity", "LOW")
						.param("description", "Leak confirmed after recent repair")
						.param("confirmRecentlyResolved", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.mergedIntoExisting").value(false));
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
				.andExpect(jsonPath("$.activeLeaks").value(9))
				.andExpect(jsonPath("$.waterSavedAllTime").value(org.hamcrest.Matchers.greaterThan(0.0)))
				.andExpect(jsonPath("$.waterSavedThisMonth").value(org.hamcrest.Matchers.greaterThan(0.0)))
				.andExpect(jsonPath("$.waterSavedThisWeek").value(org.hamcrest.Matchers.greaterThan(0.0)));
	}

	@Test
	@Transactional
	void adminCanCreateTechnicianAndNewAccountCanAuthenticate() throws Exception {
		String email = "field.tech.addition@aquaguard.test";
		String password = "TempTechPass2026!";
		String requestBody = "{\"name\":\"New Field Technician\",\"email\":\"" + email
				+ "\",\"password\":\"" + password + "\"}";
		var admin = user("admin@aquaguard.local").roles("ADMIN");

		mockMvc.perform(post("/api/admin/technicians")
						.with(admin).with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.name").value("New Field Technician"))
				.andExpect(jsonPath("$.email").value(email));

		mockMvc.perform(get("/api/admin/dashboard").with(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.technicians").isArray())
				.andExpect(content().string(org.hamcrest.Matchers.containsString(email)));

		mockMvc.perform(post("/login").with(csrf())
						.param("username", email).param("password", password))
				.andExpect(status().is3xxRedirection())
				.andExpect(header().string("Location", "/technician.html"));

		mockMvc.perform(post("/api/admin/technicians")
						.with(user(email).roles("TECHNICIAN")).with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/admin/technicians")
						.with(admin).with(csrf())
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("An account with this email already exists."));
	}

	@Test
	@Transactional
	void adminCanDeleteTechnicianAndDetachAssignedReportsButTechniciansCannot() throws Exception {
		UserAccount technician = users.save(new UserAccount(
				"Temporary Technician", "temporary.delete@aquaguard.test", "unused",
				UserRole.TECHNICIAN, null));
		LocationZone zone = zones.findAll().get(0);
		Instant now = Instant.now();
		LeakReport openReport = reports.save(new LeakReport(
				"WTR-DEL-TECH-O", "Deletion Test", zone, LeakType.DRIPPING_TAP, LeakSeverity.LOW,
				3, "Open ticket assigned to a technician being deleted.", null, LeakStatus.IN_PROGRESS,
				0, technician, now.minus(2, ChronoUnit.HOURS), null, BigDecimal.ZERO));
		LeakReport resolvedReport = reports.save(new LeakReport(
				"WTR-DEL-TECH-R", "Deletion Test", zone, LeakType.DRIPPING_TAP, LeakSeverity.LOW,
				3, "Resolved ticket assigned to a technician being deleted.", null, LeakStatus.RESOLVED,
				0, technician, now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS),
				new BigDecimal("9.00")));
		reports.flush();

		mockMvc.perform(delete("/api/admin/technicians/" + technician.getId())
						.with(user("liam@aquaguard.local").roles("TECHNICIAN")).with(csrf()))
				.andExpect(status().isForbidden());
		assertTrue(users.findById(technician.getId()).isPresent());

		Long adminId = users.findByEmailIgnoreCase("admin@aquaguard.local").orElseThrow().getId();
		mockMvc.perform(delete("/api/admin/technicians/" + adminId)
						.with(user("admin@aquaguard.local").roles("ADMIN")).with(csrf()))
				.andExpect(status().isBadRequest());
		assertTrue(users.findById(adminId).isPresent());

		mockMvc.perform(delete("/api/admin/technicians/" + technician.getId())
						.with(user("admin@aquaguard.local").roles("ADMIN")).with(csrf()))
				.andExpect(status().isNoContent());

		assertTrue(users.findById(technician.getId()).isEmpty());
		assertEquals(LeakStatus.REPORTED, reports.findById(openReport.getId()).orElseThrow().getStatus());
		assertNull(reports.findById(openReport.getId()).orElseThrow().getAssignedTechnician());
		assertEquals(LeakStatus.RESOLVED, reports.findById(resolvedReport.getId()).orElseThrow().getStatus());
		assertNull(reports.findById(resolvedReport.getId()).orElseThrow().getAssignedTechnician());
	}

	@Test
	@Transactional
	void onlyAdminsCanDeleteTicketsAndResolvedDeletionUpdatesSavedWaterTotals() throws Exception {
		LocationZone zone = zones.save(new LocationZone(
				"Delete API Test Block", "Ground", "Storage room", 19.2703, 73.1603, "delete-api-test-block"));
		String beforeUrl = imageStorage.store(new MockMultipartFile("beforeImage", "before.jpg", "image/jpeg",
				new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff}));
		String afterUrl = imageStorage.store(new MockMultipartFile("afterImage", "after.jpg", "image/jpeg",
				new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff}));
		Instant resolvedAt = Instant.now();
		LeakReport report = new LeakReport(
				"WTR-DELETE-TEST", "Delete API Test", zone, LeakType.DRIPPING_TAP, LeakSeverity.LOW,
				3, "Temporary resolved ticket used for deletion verification.", beforeUrl,
				LeakStatus.RESOLVED, 0, null, resolvedAt.minus(1, ChronoUnit.HOURS), resolvedAt,
				new BigDecimal("125.00"));
		report.setAfterImageUrl(afterUrl);
		reports.save(report);
		Long reportId = report.getId();
		Path beforePhoto = imageStorage.getUploadDirectory().resolve(beforeUrl.substring("/uploads/".length()));
		Path afterPhoto = imageStorage.getUploadDirectory().resolve(afterUrl.substring("/uploads/".length()));
		var admin = user("admin@aquaguard.local").roles("ADMIN");
		double savedBefore = JsonPath.read(mockMvc.perform(get("/api/admin/dashboard").with(admin))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.totalLitersSaved");

		try {
			mockMvc.perform(delete("/api/admin/reports/" + reportId)
							.with(user("liam@aquaguard.local").roles("TECHNICIAN"))
							.with(csrf()))
					.andExpect(status().isForbidden());
			assertTrue(reports.findById(reportId).isPresent());
			assertTrue(Files.exists(beforePhoto));
			assertTrue(Files.exists(afterPhoto));

			mockMvc.perform(delete("/api/admin/reports/" + reportId).with(admin).with(csrf()))
					.andExpect(status().isNoContent());
			assertTrue(reports.findById(reportId).isEmpty());
			assertFalse(Files.exists(beforePhoto));
			assertFalse(Files.exists(afterPhoto));

			double savedAfter = JsonPath.read(mockMvc.perform(get("/api/admin/dashboard").with(admin))
					.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.totalLitersSaved");
			assertEquals(125.0, savedBefore - savedAfter, 0.01);
		} finally {
			Files.deleteIfExists(beforePhoto);
			Files.deleteIfExists(afterPhoto);
		}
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

	@Test
	@Transactional
	void technicianCanAddMissingBeforePhotoWithRepairProof() throws Exception {
		LeakReport report = reports.findByTrackingCodeIgnoreCase("WTR-1003").orElseThrow();
		report.setBeforeImageUrl(null);
		MockMultipartFile beforePhoto = new MockMultipartFile("beforeImage", "before.jpg", "image/jpeg",
				new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff});
		MockMultipartFile afterPhoto = new MockMultipartFile("afterImage", "after.jpg", "image/jpeg",
				new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff});
		MvcResult result = mockMvc.perform(multipart("/api/technician/reports/" + report.getId() + "/resolve")
						.file(beforePhoto)
						.file(afterPhoto)
						.with(csrf())
						.with(user("liam@aquaguard.local").roles("TECHNICIAN")))
				.andReturn();
		String responseBody = result.getResponse().getContentAsString();
		String beforeImageUrl = JsonPath.read(responseBody, "$.beforeImageUrl");
		String afterImageUrl = JsonPath.read(responseBody, "$.afterImageUrl");
		Path storedBeforePhoto = imageStorage.getUploadDirectory()
				.resolve(beforeImageUrl.substring("/uploads/".length()));
		Path storedAfterPhoto = imageStorage.getUploadDirectory()
				.resolve(afterImageUrl.substring("/uploads/".length()));
		try {
			status().isOk().match(result);
			jsonPath("$.status").value("PENDING_VERIFICATION").match(result);
			jsonPath("$.beforeImageUrl").isNotEmpty().match(result);
			jsonPath("$.afterImageUrl").isNotEmpty().match(result);
		} finally {
			Files.deleteIfExists(storedBeforePhoto);
			Files.deleteIfExists(storedAfterPhoto);
		}
	}
}
