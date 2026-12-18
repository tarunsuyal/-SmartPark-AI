package in.smartpark;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class RulesTest {
  @Test
  void registration() {
    assertEquals("UK07AB1234", Rules.plate("uk 07-ab 1234"));
    assertThrows(IllegalArgumentException.class, () -> Rules.plate("invalid"));
  }

  @Test
  void categories() {
    assertFalse(Rules.Vehicle.TRUCK.fits("COMPACT"));
    assertTrue(Rules.Vehicle.MOTORCYCLE.fits("MOTORCYCLE"));
    assertEquals(List.of("COMPACT", "LARGE"), Rules.Vehicle.CAR.types);
  }

  @Test
  void rounding() {
    Instant n = Instant.EPOCH;
    var rate = BigDecimal.TEN;
    for (int sec : new int[] {0, 1, 3599, 3600})
      assertEquals(rate, Rules.fee(n, n.plusSeconds(sec), rate));
    assertEquals(BigDecimal.valueOf(20), Rules.fee(n, n.plusSeconds(3600).plusNanos(1), rate));
    assertThrows(IllegalArgumentException.class, () -> Rules.fee(n, n.minusSeconds(1), rate));
  }

  @Test
  void outsiderCannotEnterAnotherDriversCar() {
    var store = mock(Store.class);
    var user = new Account("A", "a@example.com", "unused", "USER");
    user.id = 1L;
    when(store.one("SELECT * FROM vehicles WHERE id=? FOR UPDATE", 9L))
        .thenReturn(Map.of("owner_id", 2L));
    var svc = new ParkingService(store, Clock.systemUTC());
    assertEquals(
        403,
        assertThrows(ResponseStatusException.class, () -> svc.enter(user, 1, 9, UUID.randomUUID()))
            .getStatusCode()
            .value());
  }
}
