package dev.inspecto.core.estimate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RepairQuantityTest {

  @Test
  void calculatesPlasterFillerAndRoundsThePurchaseUpToAWholePackage() {
    BigDecimal area = RepairQuantity.areaM2(200, 160);
    BigDecimal filler = RepairQuantity.fillerKg(area, 5, BigDecimal.ONE);

    assertThat(area).isEqualByComparingTo("0.032");
    assertThat(filler).isEqualByComparingTo("0.16");
    assertThat(RepairQuantity.packages(filler, BigDecimal.ZERO, BigDecimal.valueOf(5)))
        .isEqualTo(1);
    assertThat(RepairQuantity.packages(filler, filler, BigDecimal.valueOf(5))).isZero();
  }

  @Test
  void countsWholeRollsUsingPatternRepeatAndExistingPanels() {
    int panels = RepairQuantity.panels(4000, 1060);
    int cut = RepairQuantity.cutLengthMm(2500, 100, 640, null);

    assertThat(panels).isEqualTo(4);
    assertThat(cut).isEqualTo(3200);
    assertThat(RepairQuantity.rolls(panels, 0, 10050, cut)).isEqualTo(2);
    assertThat(RepairQuantity.rolls(panels, 1, 10050, cut)).isEqualTo(1);
    assertThat(RepairQuantity.rolls(panels, 4, 10050, cut)).isZero();
  }

  @Test
  void acceptsConfirmedCutAndRejectsImpossibleMeasurements() {
    assertThat(RepairQuantity.cutLengthMm(2500, 100, 640, 3100)).isEqualTo(3100);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> RepairQuantity.cutLengthMm(2500, 100, 640, 2599));
    assertThatIllegalArgumentException().isThrownBy(() -> RepairQuantity.rolls(4, 0, 3100, 3200));
  }
}
