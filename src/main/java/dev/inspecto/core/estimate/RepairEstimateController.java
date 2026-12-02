package dev.inspecto.core.estimate;

import dev.inspecto.core.estimate.RepairEstimateDtos.Estimate;
import dev.inspecto.core.estimate.RepairEstimateDtos.Request;
import dev.inspecto.core.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Calculates repair estimates for defects of the signed-in inspector's properties. */
@RestController
@RequestMapping("/api/v1/defects/{defectId}/repair-estimate")
@PreAuthorize("hasAnyRole('INSPECTOR', 'ADMIN')")
public class RepairEstimateController {

  private final RepairEstimateService estimates;

  /** Creates the controller. */
  public RepairEstimateController(RepairEstimateService estimates) {
    this.estimates = estimates;
  }

  /** Calculates an estimate from confirmed measurements. */
  @PostMapping
  public Estimate calculate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID defectId,
      @Valid @RequestBody Request request) {
    return estimates.calculate(defectId, CurrentUser.id(jwt), request);
  }
}
