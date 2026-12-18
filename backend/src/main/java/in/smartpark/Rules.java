package in.smartpark;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

final class Rules {
  enum Vehicle {
    MOTORCYCLE(10, "MOTORCYCLE"),
    CAR(30, "COMPACT", "LARGE"),
    TRUCK(50, "LARGE");
    final BigDecimal rate;
    final List<String> types;

    Vehicle(int rate, String... categories) {
      this.rate = BigDecimal.valueOf(rate);
      types = List.of(categories);
    }

    boolean fits(String type) {
      return types.contains(type);
    }
  }

  enum Size {
    MOTORCYCLE,
    COMPACT,
    LARGE
  }

  enum State {
    AVAILABLE,
    OCCUPIED,
    RESERVED,
    OUT_OF_SERVICE
  }

  static String plate(String raw) {
    String value = raw.toUpperCase(Locale.ROOT).replaceAll("[ -]", "");
    if (!value.matches("([A-Z]{2}[0-9]{1,2}[A-Z]{0,3}[0-9]{4}|[0-9]{2}BH[0-9]{4}[A-Z]{1,2})"))
      throw new IllegalArgumentException(
          "Use an Indian registration like UK07AB1234 or 23BH1234AA");
    return value;
  }

  static BigDecimal fee(Instant start, Instant end, BigDecimal rate) {
    if (end.isBefore(start)) throw new IllegalArgumentException("Exit precedes entry");
    var time = Duration.between(start, end);
    long hours = time.toHours() + (time.minusHours(time.toHours()).isZero() ? 0 : 1);
    return rate.multiply(BigDecimal.valueOf(Math.max(1, hours)));
  }
}
