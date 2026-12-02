package dev.inspecto.core.estimate;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.inspecto.core.estimate.RepairEstimateDtos.Code;
import dev.inspecto.core.estimate.RepairEstimateDtos.Kind;
import dev.inspecto.core.estimate.RepairEstimateDtos.MoneyRange;
import dev.inspecto.core.estimate.RepairEstimateDtos.Unit;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MappingIterator;
import tools.jackson.dataformat.csv.CsvMapper;
import tools.jackson.dataformat.csv.CsvSchema;

/** Local, operator-supplied snapshot. Reloading prices requires restarting the service. */
@Component
public final class RepairPriceCatalog {

  private final Map<Key, Price> prices;

  /** Loads the configured file. A missing setting enables calculations with unavailable prices. */
  public RepairPriceCatalog(@Value("${inspecto.repair-estimate.price-file:}") String file) {
    prices = file.isBlank() ? Map.of() : load(Path.of(file));
  }

  Price find(String city, Code code) {
    return prices.get(new Key(cityKey(city), code));
  }

  private static Map<Key, Price> load(Path path) {
    Map<Key, Price> entries = new HashMap<>();
    Map<OfferGroup, String> offers = new HashMap<>();
    var reader =
        CsvMapper.builder().build().readerFor(Row.class).with(CsvSchema.emptySchema().withHeader());
    try (var input = Files.newInputStream(path);
        MappingIterator<Row> rows = reader.readValues(input)) {
      while (rows.hasNextValue()) {
        add(entries, offers, rows.nextValue());
      }
    } catch (IOException | IllegalArgumentException error) {
      throw new IllegalStateException("Cannot read the configured repair price list", error);
    }
    return Map.copyOf(entries);
  }

  private static void add(Map<Key, Price> entries, Map<OfferGroup, String> offers, Row row) {
    String city = cityKey(required(row.city()));
    Code code = Code.valueOf(enumName(row.code()));
    String offer = required(row.offer());
    OfferGroup group = new OfferGroup(city, code.kind() == Kind.MATERIAL);
    String currentOffer = offers.putIfAbsent(group, offer);
    if (currentOffer != null && !currentOffer.equals(offer)) {
      throw new IllegalArgumentException("Multiple repair offers of the same kind for one city");
    }
    if (entries.putIfAbsent(new Key(city, code), row.price(code)) != null) {
      throw new IllegalArgumentException("Duplicate repair price for city and code");
    }
  }

  private static String required(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Required repair price field is empty");
    }
    return value.strip();
  }

  @SuppressFBWarnings(
      value = "SECUNI",
      justification =
          "NFC and locale-independent case folding match city labels for price lookup, not resource access.")
  private static String cityKey(String city) {
    return Normalizer.normalize(city.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
  }

  private static String enumName(String value) {
    String name = required(value);
    if (!name.matches("[A-Za-z0-9_]+")) {
      throw new IllegalArgumentException("Repair price code or unit is not ASCII");
    }
    return name.toUpperCase(Locale.ROOT);
  }

  private static BigDecimal optionalPositive(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    BigDecimal result = new BigDecimal(value.strip());
    if (result.signum() <= 0
        || result.scale() > 6
        || result.compareTo(BigDecimal.valueOf(100000)) > 0) {
      throw new IllegalArgumentException("Invalid positive repair product specification");
    }
    return result;
  }

  private static Integer optionalSize(String value) {
    BigDecimal size = optionalPositive(value);
    return size == null ? null : Integer.valueOf(size.intValueExact());
  }

  private record Key(String city, Code code) {}

  private record OfferGroup(String city, boolean materials) {}

  record Price(MoneyRange rate, Provenance origin, Product product) {}

  record Provenance(String source, LocalDate observedOn, LocalDate validUntil) {
    boolean currentOn(LocalDate day) {
      return !day.isBefore(observedOn) && !day.isAfter(validUntil);
    }
  }

  record Product(
      BigDecimal capacity,
      BigDecimal consumption,
      Integer maxDepthMm,
      Integer rollWidthMm,
      Integer rollLengthMm) {

    boolean matchesRoll(int widthMm, int lengthMm) {
      return rollWidthMm != null
          && rollWidthMm == widthMm
          && rollLengthMm != null
          && rollLengthMm == lengthMm;
    }
  }

  private record Row(
      String city,
      String offer,
      String code,
      String unit,
      String low,
      String high,
      String source,
      @JsonProperty("observed_on") String observedOn,
      @JsonProperty("valid_until") String validUntil,
      @JsonProperty("package_capacity") String packageCapacity,
      String consumption,
      @JsonProperty("max_depth_mm") String maxDepthMm,
      @JsonProperty("roll_width_mm") String rollWidthMm,
      @JsonProperty("roll_length_mm") String rollLengthMm) {

    Price price(Code expectedCode) {
      requireUnit(expectedCode);
      return new Price(amount(), provenance(), product());
    }

    private void requireUnit(Code expectedCode) {
      if (Unit.valueOf(enumName(unit)) != expectedCode.unit()) {
        throw new IllegalArgumentException("Wrong unit for repair price " + expectedCode);
      }
    }

    private MoneyRange amount() {
      BigDecimal lower = new BigDecimal(required(low));
      BigDecimal upper = new BigDecimal(required(high));
      if (lower.signum() < 0
          || lower.compareTo(upper) > 0
          || upper.compareTo(BigDecimal.valueOf(1000000000)) > 0
          || lower.scale() > 2
          || upper.scale() > 2) {
        throw new IllegalArgumentException("Invalid repair price range");
      }
      return new MoneyRange(lower, upper);
    }

    private Provenance provenance() {
      LocalDate observed = LocalDate.parse(required(observedOn));
      LocalDate valid = LocalDate.parse(required(validUntil));
      if (valid.isBefore(observed)) {
        throw new IllegalArgumentException("Invalid repair price dates");
      }
      return new Provenance(required(source), observed, valid);
    }

    private Product product() {
      return new Product(
          optionalPositive(packageCapacity),
          optionalPositive(consumption),
          optionalSize(maxDepthMm),
          optionalSize(rollWidthMm),
          optionalSize(rollLengthMm));
    }
  }
}
