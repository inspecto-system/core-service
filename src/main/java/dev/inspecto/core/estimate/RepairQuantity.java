package dev.inspecto.core.estimate;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Quantity calculations shared by the wall repair estimate scenarios. */
final class RepairQuantity {

  private RepairQuantity() {}

  static BigDecimal areaM2(int widthMm, int heightMm) {
    return BigDecimal.valueOf((long) widthMm * heightMm, 6);
  }

  static BigDecimal fillerKg(BigDecimal areaM2, int depthMm, BigDecimal kgPerM2Mm) {
    return areaM2.multiply(BigDecimal.valueOf(depthMm)).multiply(kgPerM2Mm);
  }

  static int packages(BigDecimal required, BigDecimal stock, BigDecimal packageCapacity) {
    BigDecimal toPurchase = required.subtract(stock).max(BigDecimal.ZERO);
    return toPurchase.divide(packageCapacity, 0, RoundingMode.CEILING).intValueExact();
  }

  static int panels(int wallWidthMm, int rollWidthMm) {
    return Math.ceilDiv(wallWidthMm, rollWidthMm);
  }

  static int cutLengthMm(int heightMm, int trimMm, int repeatMm, Integer confirmedCutMm) {
    int withTrim = heightMm + trimMm;
    if (confirmedCutMm != null) {
      if (confirmedCutMm < withTrim) {
        throw new IllegalArgumentException("Cut length must cover panel height and trim");
      }
      return confirmedCutMm;
    }
    return repeatMm == 0 ? withTrim : Math.ceilDiv(withTrim, repeatMm) * repeatMm;
  }

  static int rolls(int panels, int stockPanels, int rollLengthMm, int cutLengthMm) {
    int panelsToBuy = Math.max(0, panels - stockPanels);
    if (panelsToBuy == 0) {
      return 0;
    }
    int panelsPerRoll = rollLengthMm / cutLengthMm;
    if (panelsPerRoll == 0) {
      throw new IllegalArgumentException("One cut does not fit the selected roll");
    }
    return Math.ceilDiv(panelsToBuy, panelsPerRoll);
  }
}
