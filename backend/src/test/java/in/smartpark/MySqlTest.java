package in.smartpark;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_TESTS", matches = "true")
class MySqlTest {
  @Autowired ParkingService service;
  @Autowired Store s;
  @Autowired Accounts accounts;
  @Autowired TransactionTemplate tx;

  @Test
  void lastSlotAndPaymentRetries() throws Exception {
    var admin = accounts.findAll().stream().filter(Account::admin).findFirst().orElseThrow();
    var tag = UUID.randomUUID().toString().substring(0, 8);
    long loc =
        s.insert("INSERT INTO parking_locations(name,address) VALUES(?,'Test')", "Test-" + tag);
    long floor =
        s.insert("INSERT INTO parking_floors(location_id,level_no,label) VALUES(?,0,'G')", loc);
    long slot =
        s.insert(
            "INSERT INTO parking_slots(floor_id,code,category) VALUES(?,'C01','COMPACT')", floor);
    List<Long> cars = new ArrayList<>();
    for (int i = 0; i < 2; i++)
      cars.add(
          s.insert(
              "INSERT INTO vehicles(owner_id,plate_key,category) VALUES(?,?,'CAR')",
              admin.id,
              tag + i));
    tx.executeWithoutResult(
        status -> {
          s.update("UPDATE parking_slots SET status='RESERVED' WHERE id=?", slot);
          status.setRollbackOnly();
        });
    assertEquals(
        "AVAILABLE", s.one("SELECT status FROM parking_slots WHERE id=?", slot).get("status"));
    var gate = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results =
          cars.stream()
              .map(
                  car ->
                      pool.submit(
                          () -> {
                            gate.await();
                            try {
                              service.enter(admin, loc, car, UUID.randomUUID());
                              return 201;
                            } catch (ResponseStatusException e) {
                              return e.getStatusCode().value();
                            }
                          }))
              .toList();
      gate.countDown();
      assertEquals(Set.of(201, 409), Set.of(results.get(0).get(), results.get(1).get()));
    }
    var row = s.one("SELECT * FROM parking_tickets WHERE active_slot_id=?", slot);
    UUID code = UUID.fromString((String) row.get("ticket_code"));
    long winner = Store.id(row, "vehicle_id");
    assertThrows(
        ResponseStatusException.class, () -> service.enter(admin, loc, winner, UUID.randomUUID()));
    service.enter(admin, loc, winner, UUID.fromString((String) row.get("entry_key")));
    service.exit(admin, code, UUID.randomUUID(), true);
    assertEquals(
        "OCCUPIED", s.one("SELECT status FROM parking_slots WHERE id=?", slot).get("status"));
    var key = UUID.randomUUID();
    service.exit(admin, code, key, false);
    service.exit(admin, code, key, false);
    assertEquals(2, s.rows("SELECT id FROM payments WHERE ticket_id=?", row.get("id")).size());
    assertEquals(
        "AVAILABLE", s.one("SELECT status FROM parking_slots WHERE id=?", slot).get("status"));
  }
}
