package dev.inspecto.core.inspection;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.inspecto.core.estimate.RepairEstimateDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Confirmed repair instructions and the estimate calculated at confirmation time. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ObservationRepairPlan(
    Details details, Instant confirmedAt, RepairEstimateDtos.Estimate estimate) {

  /** Text reviewed by the inspector. */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Details(
      @Size(min = 1, max = 1000) String severityReason,
      @NotNull @Size(min = 1, max = 20) List<@NotBlank @Size(max = 300) String> work,
      @NotNull @Size(max = 20) List<@NotBlank @Size(max = 300) String> materials) {

    /** Copies supplied lists. Missing lists are rejected by Bean Validation. */
    public Details {
      work = work == null ? null : List.copyOf(work);
      materials = materials == null ? null : List.copyOf(materials);
    }
  }

  /** Confirmation request with optimistic version and optional estimate measurements. */
  public record Request(
      @NotNull @Min(0) Long version,
      @NotNull @Valid Details details,
      @Valid RepairEstimateDtos.Request estimateRequest) {}
}
