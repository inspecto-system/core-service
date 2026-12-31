package dev.inspecto.core.estimate;

import dev.inspecto.core.common.error.ApiException;
import dev.inspecto.core.common.error.ErrorCode;
import dev.inspecto.core.dictionary.DefectCategoryRepository;
import dev.inspecto.core.dictionary.ElementGroup;
import dev.inspecto.core.estimate.RepairEstimateDtos.Estimate;
import dev.inspecto.core.estimate.RepairEstimateDtos.PlasterRequest;
import dev.inspecto.core.estimate.RepairEstimateDtos.Request;
import dev.inspecto.core.estimate.RepairEstimateDtos.Scenario;
import dev.inspecto.core.estimate.RepairEstimateDtos.WallpaperRequest;
import dev.inspecto.core.inspection.Defect;
import dev.inspecto.core.inspection.InspectionAccess;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves the owned defect and delegates arithmetic to an estimate at the local price date. */
@Service
public class RepairEstimateService {

  private static final ZoneId PRICE_ZONE = ZoneId.of("Europe/Moscow");

  private final InspectionAccess access;
  private final DefectCategoryRepository categories;
  private final RepairPriceCatalog catalog;
  private final Clock clock;

  /** Creates the estimate service. */
  public RepairEstimateService(
      InspectionAccess access,
      DefectCategoryRepository categories,
      RepairPriceCatalog catalog,
      Clock clock) {
    this.access = access;
    this.categories = categories;
    this.catalog = catalog;
    this.clock = clock;
  }

  /** Calculates a read-only estimate without storing measurements or prices. */
  @Transactional(readOnly = true)
  public Estimate calculate(UUID defectId, UUID userId, Request request) {
    requireScenario(access.ownedDefect(defectId, userId), request.scenario());
    String city = request.city().strip();
    LocalDate asOf = LocalDate.now(clock.withZone(PRICE_ZONE));
    RepairQuote quote = new RepairQuote(catalog, city, asOf);
    try {
      switch (request) {
        case PlasterRequest plaster -> quote.plaster(plaster);
        case WallpaperRequest wallpaper -> quote.wallpaper(wallpaper);
      }
    } catch (IllegalArgumentException error) {
      throw new ApiException(ErrorCode.VALIDATION_ERROR, error.getMessage(), error);
    }
    return quote.result(request.scenario());
  }

  /** Creates an estimate for a confirmed plan in the property city. */
  @Transactional(readOnly = true)
  public Estimate calculateForProperty(
      UUID defectId, UUID userId, String propertyCity, Request request) {
    if (propertyCity == null
        || !RepairPriceCatalog.cityKey(propertyCity)
            .equals(RepairPriceCatalog.cityKey(request.city()))) {
      throw new ApiException(
          ErrorCode.VALIDATION_ERROR, "Estimate city must match the property city");
    }
    return calculate(defectId, userId, request);
  }

  private void requireScenario(Defect defect, Scenario scenario) {
    if (defect.getElementGroup() != ElementGroup.WALLS) {
      throw new ApiException(ErrorCode.VALIDATION_ERROR, "Repair estimate requires a wall defect");
    }
    String category = scenario == Scenario.PLASTER ? "SPALLING" : "WALLPAPER";
    var supported = categories.findByCodeAndOwnerIdIsNull(category);
    if (supported.isEmpty() || !supported.get().getId().equals(defect.fields().categoryId())) {
      throw new ApiException(
          ErrorCode.VALIDATION_ERROR, "Repair scenario does not match the defect category");
    }
  }
}
