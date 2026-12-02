package dev.inspecto.core.estimate;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Request and response models of the preliminary repair estimate API. */
public final class RepairEstimateDtos {

  private static final String MAX_AREA_OR_STOCK = "10000";

  private RepairEstimateDtos() {}

  public enum Scenario {
    PLASTER,
    WALLPAPER_PANEL,
    WALLPAPER_WALL
  }

  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "scenario", visible = true)
  @JsonSubTypes({
    @JsonSubTypes.Type(value = PlasterRequest.class, name = "PLASTER"),
    @JsonSubTypes.Type(
        value = WallpaperRequest.class,
        names = {"WALLPAPER_PANEL", "WALLPAPER_WALL"})
  })
  public sealed interface Request permits PlasterRequest, WallpaperRequest {
    Scenario scenario();

    String city();
  }

  public record PlasterRequest(
      Scenario scenario,
      @NotBlank @Size(max = 120) String city,
      @NotNull @Positive @Max(100000) Integer widthMm,
      @NotNull @Positive @Max(100000) Integer heightMm,
      @NotNull @Positive @Max(1000) Integer depthMm,
      @NotNull @Positive @DecimalMax(MAX_AREA_OR_STOCK) BigDecimal finishAreaM2,
      @NotNull @Positive @Max(10) Integer paintCoats,
      @PositiveOrZero @DecimalMax(MAX_AREA_OR_STOCK) BigDecimal fillerStockKg,
      @PositiveOrZero @DecimalMax(MAX_AREA_OR_STOCK) BigDecimal primerStockCoverageM2,
      @PositiveOrZero @DecimalMax(MAX_AREA_OR_STOCK) BigDecimal paintStockCoverageM2)
      implements Request {}

  public record WallpaperRequest(
      Scenario scenario,
      @NotBlank @Size(max = 120) String city,
      @NotNull @Positive @Max(100000) Integer widthMm,
      @NotNull @Positive @Max(100000) Integer heightMm,
      @NotNull @Positive @Max(100000) Integer rollWidthMm,
      @NotNull @Positive @Max(100000) Integer rollLengthMm,
      @PositiveOrZero @Max(100000) Integer trimMm,
      @PositiveOrZero @Max(100000) Integer repeatMm,
      @Positive @Max(100000) Integer cutLengthMm,
      @PositiveOrZero @Max(10000) Integer stockPanels,
      @PositiveOrZero @DecimalMax(MAX_AREA_OR_STOCK) BigDecimal glueStockCoverageM2)
      implements Request {}

  public enum Kind {
    LABOR,
    MATERIAL,
    MINIMUM,
    VISIT
  }

  public enum Unit {
    M2,
    PACK,
    ROLL,
    ORDER,
    VISIT
  }

  public enum Code {
    PLASTER_PREPARE(Kind.LABOR, Unit.M2),
    PLASTER_FILL(Kind.LABOR, Unit.M2),
    PLASTER_FINISH(Kind.LABOR, Unit.M2),
    WALLPAPER_REMOVE(Kind.LABOR, Unit.M2),
    WALLPAPER_HANG_PLAIN(Kind.LABOR, Unit.M2),
    WALLPAPER_HANG_MATCHED(Kind.LABOR, Unit.M2),
    FILLER(Kind.MATERIAL, Unit.PACK),
    PRIMER(Kind.MATERIAL, Unit.PACK),
    PAINT(Kind.MATERIAL, Unit.PACK),
    WALLPAPER(Kind.MATERIAL, Unit.ROLL),
    GLUE(Kind.MATERIAL, Unit.PACK),
    MINIMUM_ORDER(Kind.MINIMUM, Unit.ORDER),
    VISIT(Kind.VISIT, Unit.VISIT);

    private final Kind kind;
    private final Unit unit;

    Code(Kind kind, Unit unit) {
      this.kind = kind;
      this.unit = unit;
    }

    Kind kind() {
      return kind;
    }

    Unit unit() {
      return unit;
    }
  }

  public enum LineStatus {
    PRICED,
    IN_STOCK,
    MISSING_PRICE,
    EXPIRED_PRICE,
    MISSING_PRODUCT_SPEC
  }

  public enum EstimateStatus {
    COMPLETE,
    INCOMPLETE
  }

  public record MoneyRange(
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal low,
      @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal high) {

    static final MoneyRange ZERO = new MoneyRange(BigDecimal.ZERO, BigDecimal.ZERO);

    /** Keeps currency values at two fractional digits. */
    public MoneyRange {
      low = low.setScale(2, RoundingMode.HALF_UP);
      high = high.setScale(2, RoundingMode.HALF_UP);
    }

    MoneyRange times(BigDecimal quantity) {
      return new MoneyRange(low.multiply(quantity), high.multiply(quantity));
    }

    MoneyRange plus(MoneyRange other) {
      return new MoneyRange(low.add(other.low), high.add(other.high));
    }

    MoneyRange atLeast(MoneyRange other) {
      return new MoneyRange(low.max(other.low), high.max(other.high));
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Line(
      Code code,
      Kind kind,
      LineStatus status,
      BigDecimal quantity,
      Unit unit,
      MoneyRange amount,
      String source,
      LocalDate observedOn,
      LocalDate validUntil) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Estimate(
      Scenario scenario,
      String city,
      LocalDate asOf,
      String currency,
      EstimateStatus status,
      List<Line> lines,
      MoneyRange laborSubtotal,
      MoneyRange materialSubtotal,
      MoneyRange visitSubtotal,
      MoneyRange pricedSubtotal,
      MoneyRange total) {

    /** Takes an immutable snapshot of the returned lines. */
    public Estimate {
      lines = List.copyOf(lines);
    }
  }
}
