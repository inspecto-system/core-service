package dev.inspecto.core.estimate;

import dev.inspecto.core.estimate.RepairEstimateDtos.Code;
import dev.inspecto.core.estimate.RepairEstimateDtos.Estimate;
import dev.inspecto.core.estimate.RepairEstimateDtos.EstimateStatus;
import dev.inspecto.core.estimate.RepairEstimateDtos.Kind;
import dev.inspecto.core.estimate.RepairEstimateDtos.Line;
import dev.inspecto.core.estimate.RepairEstimateDtos.LineStatus;
import dev.inspecto.core.estimate.RepairEstimateDtos.MoneyRange;
import dev.inspecto.core.estimate.RepairEstimateDtos.PlasterRequest;
import dev.inspecto.core.estimate.RepairEstimateDtos.Scenario;
import dev.inspecto.core.estimate.RepairEstimateDtos.WallpaperRequest;
import dev.inspecto.core.estimate.RepairPriceCatalog.Price;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Prices the required operations and materials for one request. */
final class RepairQuote {

  private final RepairPriceCatalog catalog;
  private final String city;
  private final LocalDate asOf;
  private final List<Line> lines = new ArrayList<>();

  RepairQuote(RepairPriceCatalog catalog, String city, LocalDate asOf) {
    this.catalog = catalog;
    this.city = city;
    this.asOf = asOf;
  }

  void plaster(PlasterRequest request) {
    BigDecimal repairArea = RepairQuantity.areaM2(request.widthMm(), request.heightMm());
    if (request.finishAreaM2().compareTo(repairArea) < 0) {
      throw new IllegalArgumentException("Finish area must cover the area to fill");
    }
    add(Code.PLASTER_PREPARE, repairArea);
    add(Code.PLASTER_FILL, repairArea);
    add(Code.PLASTER_FINISH, request.finishAreaM2());
    filler(repairArea, request);
    pack(Code.PRIMER, request.finishAreaM2(), request.primerStockCoverageM2());
    pack(
        Code.PAINT,
        request.finishAreaM2().multiply(BigDecimal.valueOf(request.paintCoats())),
        request.paintStockCoverageM2());
  }

  private void filler(BigDecimal area, PlasterRequest request) {
    Price price = catalog.find(city, Code.FILLER);
    if (price == null
        || price.product().consumption() == null
        || price.product().maxDepthMm() == null) {
      missingSpec(Code.FILLER, price);
      return;
    }
    if (request.depthMm() > price.product().maxDepthMm()) {
      throw new IllegalArgumentException("Fill depth exceeds the selected product specification");
    }
    BigDecimal quantity =
        RepairQuantity.fillerKg(area, request.depthMm(), price.product().consumption());
    pack(Code.FILLER, quantity, request.fillerStockKg());
  }

  void wallpaper(WallpaperRequest request) {
    int panels = RepairQuantity.panels(request.widthMm(), request.rollWidthMm());
    if (request.scenario() == Scenario.WALLPAPER_PANEL && panels != 1) {
      throw new IllegalArgumentException("A replacement panel cannot be wider than one roll");
    }
    int repeat = orZero(request.repeatMm());
    int cut =
        RepairQuantity.cutLengthMm(
            request.heightMm(), orZero(request.trimMm()), repeat, request.cutLengthMm());
    int rolls =
        RepairQuantity.rolls(panels, orZero(request.stockPanels()), request.rollLengthMm(), cut);
    BigDecimal area = RepairQuantity.areaM2(request.widthMm(), request.heightMm());
    add(Code.WALLPAPER_REMOVE, area);
    Code hang =
        repeat == 0 && request.cutLengthMm() == null
            ? Code.WALLPAPER_HANG_PLAIN
            : Code.WALLPAPER_HANG_MATCHED;
    add(hang, area);
    wallpaperMaterial(request, rolls);
    pack(Code.GLUE, area, request.glueStockCoverageM2());
  }

  private void wallpaperMaterial(WallpaperRequest request, int rolls) {
    Price price = catalog.find(city, Code.WALLPAPER);
    if (rolls > 0
        && price != null
        && !price.product().matchesRoll(request.rollWidthMm(), request.rollLengthMm())) {
      missingSpec(Code.WALLPAPER, price);
    } else {
      add(Code.WALLPAPER, BigDecimal.valueOf(rolls));
    }
  }

  private void pack(Code code, BigDecimal needed, BigDecimal stock) {
    BigDecimal available = Objects.requireNonNullElse(stock, BigDecimal.ZERO);
    if (needed.compareTo(available) <= 0) {
      add(code, BigDecimal.ZERO);
      return;
    }
    Price price = catalog.find(city, code);
    if (price == null || price.product().capacity() == null) {
      missingSpec(code, price);
    } else {
      add(
          code,
          BigDecimal.valueOf(
              RepairQuantity.packages(needed, available, price.product().capacity())));
    }
  }

  private void missingSpec(Code code, Price price) {
    LineStatus status = price == null ? LineStatus.MISSING_PRICE : LineStatus.MISSING_PRODUCT_SPEC;
    addLine(code, status, null, null, price);
  }

  private void add(Code code, BigDecimal quantity) {
    Price price = catalog.find(city, code);
    if (quantity.signum() == 0) {
      addLine(code, LineStatus.IN_STOCK, quantity, MoneyRange.ZERO, null);
    } else if (price == null) {
      addLine(code, LineStatus.MISSING_PRICE, quantity, null, null);
    } else if (!price.origin().currentOn(asOf)) {
      addLine(code, LineStatus.EXPIRED_PRICE, quantity, null, price);
    } else {
      addLine(code, LineStatus.PRICED, quantity, price.rate().times(quantity), price);
    }
  }

  private void addLine(
      Code code, LineStatus status, BigDecimal quantity, MoneyRange amount, Price price) {
    var provenance = price == null ? null : price.origin();
    lines.add(
        new Line(
            code,
            code.kind(),
            status,
            quantity,
            code.unit(),
            amount,
            provenance == null ? null : provenance.source(),
            provenance == null ? null : provenance.observedOn(),
            provenance == null ? null : provenance.validUntil()));
  }

  Estimate result(Scenario scenario) {
    add(Code.MINIMUM_ORDER, BigDecimal.ONE);
    add(Code.VISIT, BigDecimal.ONE);
    MoneyRange labor = subtotal(Kind.LABOR).atLeast(subtotal(Kind.MINIMUM));
    MoneyRange materials = subtotal(Kind.MATERIAL);
    MoneyRange visit = subtotal(Kind.VISIT);
    MoneyRange priced = labor.plus(materials).plus(visit);
    boolean complete = lines.stream().allMatch(line -> line.amount() != null);
    EstimateStatus status = complete ? EstimateStatus.COMPLETE : EstimateStatus.INCOMPLETE;
    return new Estimate(
        scenario,
        city,
        asOf,
        "RUB",
        status,
        lines,
        labor,
        materials,
        visit,
        priced,
        complete ? priced : null);
  }

  private MoneyRange subtotal(Kind kind) {
    return lines.stream()
        .filter(line -> line.kind() == kind)
        .map(Line::amount)
        .filter(Objects::nonNull)
        .reduce(MoneyRange.ZERO, MoneyRange::plus);
  }

  private static int orZero(Integer value) {
    return Objects.requireNonNullElse(value, 0);
  }
}
