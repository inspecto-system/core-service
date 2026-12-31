package dev.inspecto.core.inspection;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.databind.json.JsonMapper;

/** Stores a confirmed plan and estimate together as JSON. */
@Converter
public class ObservationRepairPlanConverter
    implements AttributeConverter<ObservationRepairPlan, String> {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @Override
  public String convertToDatabaseColumn(ObservationRepairPlan plan) {
    return plan == null ? null : JSON.writeValueAsString(plan);
  }

  @Override
  public ObservationRepairPlan convertToEntityAttribute(String value) {
    return value == null ? null : JSON.readValue(value, ObservationRepairPlan.class);
  }
}
