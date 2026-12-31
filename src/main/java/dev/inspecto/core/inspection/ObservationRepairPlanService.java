package dev.inspecto.core.inspection;

import dev.inspecto.core.common.error.ApiException;
import dev.inspecto.core.common.error.ErrorCode;
import dev.inspecto.core.common.error.OptimisticVersion;
import dev.inspecto.core.estimate.RepairEstimateDtos.Estimate;
import dev.inspecto.core.estimate.RepairEstimateService;
import dev.inspecto.core.property.PropertyAccess;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confirms a repair plan while the inspection remains editable. */
@Service
public class ObservationRepairPlanService {

  private final InspectionAccess access;
  private final PropertyAccess properties;
  private final RepairEstimateService estimates;
  private final DefectJournal journal;
  private final Clock clock;

  /** Creates the service. */
  public ObservationRepairPlanService(
      InspectionAccess access,
      PropertyAccess properties,
      RepairEstimateService estimates,
      DefectJournal journal,
      Clock clock) {
    this.access = access;
    this.properties = properties;
    this.estimates = estimates;
    this.journal = journal;
    this.clock = clock;
  }

  /** Stores confirmed repair text and a snapshot of the optional estimate. */
  @Transactional
  public ObservationView confirm(
      UUID observationId, UUID userId, ObservationRepairPlan.Request request) {
    DefectObservation observation = access.ownedObservation(observationId, userId);
    Inspection inspection = access.inspectionForShare(observation.getInspectionId());
    inspection.requireNotCompleted();
    OptimisticVersion.require(observation.getVersion(), request.version());
    if (observation.getStatus() != DefectStatus.OPEN) {
      throw new ApiException(
          ErrorCode.INVALID_STATE_TRANSITION, "A repair plan requires an open observation");
    }
    Estimate estimate = null;
    if (request.estimateRequest() != null) {
      String city = properties.ownedProperty(inspection.getPropertyId(), userId).fields().city();
      estimate =
          estimates.calculateForProperty(
              observation.getDefectId(), userId, city, request.estimateRequest());
    }
    Instant now = clock.instant();
    observation.confirmRepairPlan(new ObservationRepairPlan(request.details(), now, estimate), now);
    return journal.saveRepairPlan(observation);
  }
}
