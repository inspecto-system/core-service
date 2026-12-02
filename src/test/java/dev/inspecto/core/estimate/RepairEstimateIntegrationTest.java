package dev.inspecto.core.estimate;

import static dev.inspecto.core.support.Fixtures.idOf;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.inspecto.core.TestcontainersConfiguration;
import dev.inspecto.core.support.ApiUsers;
import dev.inspecto.core.support.Fixtures;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = "inspecto.repair-estimate.price-file=src/test/resources/estimate/prices.csv")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RepairEstimateIntegrationTest {

  private static final String PLASTER =
      """
      {
        "scenario":"PLASTER", "city":" Воронеж ", "widthMm":200, "heightMm":160,
        "depthMm":5, "finishAreaM2":1, "paintCoats":1,
        "primerStockCoverageM2":1, "paintStockCoverageM2":1
      }
      """;

  private static final String WALLPAPER =
      """
      {
        "scenario":"WALLPAPER_WALL", "city":"Воронеж", "widthMm":4000, "heightMm":2500,
        "rollWidthMm":1060, "rollLengthMm":10050, "trimMm":100, "repeatMm":640
      }
      """;

  @Autowired private MockMvc mockMvc;

  private Fixtures api;
  private String room;
  private String inspection;

  @BeforeEach
  void openInspection() throws Exception {
    api = new Fixtures(mockMvc, ApiUsers.newInspector(mockMvc));
    String property = api.property("Квартира");
    room = api.room(property, "Кухня", 0);
    inspection = api.startedInspection(property, "2026-10-01T09:00:00Z", List.of(room));
  }

  @Test
  void calculatesPlasterAndAppliesMinimumToWorkOnce() throws Exception {
    api.send(post(path(defect("SPALLING"))).content(PLASTER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETE"))
        .andExpect(jsonPath("$.currency").value("RUB"))
        .andExpect(jsonPath("$.city").value("Воронеж"))
        .andExpect(jsonPath("$.laborSubtotal.low").value("1500.00"))
        .andExpect(jsonPath("$.materialSubtotal.low").value("330.00"))
        .andExpect(jsonPath("$.total.low").value("1830.00"))
        .andExpect(jsonPath("$.total.high").value("1840.00"));
  }

  @Test
  void separatesWallpaperWorkAndWholeRollPurchases() throws Exception {
    api.send(post(path(defect("WALLPAPER"))).content(WALLPAPER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETE"))
        .andExpect(jsonPath("$.lines[?(@.code == 'WALLPAPER')].quantity", contains(2)))
        .andExpect(jsonPath("$.materialSubtotal.low").value("5159.00"))
        .andExpect(jsonPath("$.total.low").value("8959.00"));
  }

  @Test
  void singleWallpaperPanelCanUseMatchingStock() throws Exception {
    String panel =
        WALLPAPER
            .replace("WALLPAPER_WALL", "WALLPAPER_PANEL")
            .replace("4000", "1060")
            .replace("\"repeatMm\":640", "\"repeatMm\":640, \"stockPanels\":1");
    api.send(post(path(defect("WALLPAPER"))).content(panel))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lines[?(@.code == 'WALLPAPER')].status", contains("IN_STOCK")))
        .andExpect(jsonPath("$.total.low").value("1699.00"));
  }

  @Test
  void missingAndExpiredPricesLeaveTheEstimateIncomplete() throws Exception {
    api.send(post(path(defect("SPALLING"))).content(PLASTER.replace("Воронеж", "Липецк")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("INCOMPLETE"))
        .andExpect(jsonPath("$.total").doesNotExist())
        .andExpect(jsonPath("$.pricedSubtotal.low").value("0.00"))
        .andExpect(
            jsonPath("$.lines[?(@.code == 'PLASTER_PREPARE')].status", contains("EXPIRED_PRICE")))
        .andExpect(jsonPath("$.lines[?(@.code == 'FILLER')].status", contains("MISSING_PRICE")));
  }

  @Test
  void doesNotUseThePriceOfADifferentRoll() throws Exception {
    api.send(post(path(defect("WALLPAPER"))).content(WALLPAPER.replace("10050", "12050")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").doesNotExist())
        .andExpect(
            jsonPath("$.lines[?(@.code == 'WALLPAPER')].status", contains("MISSING_PRODUCT_SPEC")));
  }

  @Test
  void rejectsIncompatibleScenarioAndMissingMeasurements() throws Exception {
    api.send(post(path(defect("CRACK"))).content(PLASTER))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    api.send(post(path(defect("SPALLING"))).content(PLASTER.replace("\"depthMm\":5,", "")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
  }

  @Test
  void requiresAuthenticationAndHidesForeignOrMissingDefects() throws Exception {
    String id = defect("SPALLING");
    mockMvc
        .perform(post(path(id)).contentType(MediaType.APPLICATION_JSON).content(PLASTER))
        .andExpect(status().isUnauthorized());
    var stranger = new Fixtures(mockMvc, ApiUsers.newInspector(mockMvc));
    stranger.send(post(path(id)).content(PLASTER)).andExpect(status().isNotFound());
    api.send(post(path(UUID.randomUUID().toString())).content(PLASTER))
        .andExpect(status().isNotFound());
  }

  private String defect(String category) throws Exception {
    return idOf(api.defect(inspection, room, api.systemCategory(category), "Дефект стены"));
  }

  private static String path(String id) {
    return "/api/v1/defects/" + id + "/repair-estimate";
  }
}
