package in.smartpark;

import static in.smartpark.Store.*;
import static org.springframework.http.HttpStatus.*;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
class ParkingService {
  private final Store s;
  private final Clock clock;

  ParkingService(Store s, Clock clock) {
    this.s = s;
    this.clock = clock;
  }

  static final String HISTORY =
      """
      SELECT t.id,t.ticket_code,t.entered_at,t.exited_at,t.hourly_rate,t.fee,
      v.plate_key,v.category,v.owner_id,b.code,f.label,f.location_id,l.name AS location
      FROM parking_tickets t JOIN vehicles v ON t.vehicle_id=v.id
      JOIN parking_slots b ON b.id=t.slot_id JOIN parking_floors f ON b.floor_id=f.id
      JOIN parking_locations l ON l.id=f.location_id
      """;

  static void check(boolean ok, String reason) {
    if (!ok) throw new ResponseStatusException(CONFLICT, reason);
  }

  static void authorize(Account a, Map<String, Object> record) {
    if (!a.admin() && id(record, "owner_id") != a.id)
      throw new ResponseStatusException(FORBIDDEN, "Access denied");
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Object enter(Account a, long location, long vehicle, UUID request) {
    var v = s.one("SELECT * FROM vehicles WHERE id=? FOR UPDATE", vehicle);
    authorize(a, v);
    var retry = s.rows(HISTORY + " WHERE t.entry_key=? AND v.id=?", request.toString(), vehicle);
    if (!retry.isEmpty()) {
      check(id(retry.getFirst(), "location_id") == location, "Request key reused");
      return retry.getFirst();
    }
    check(
        s.rows("SELECT id FROM parking_tickets WHERE active_vehicle_id=?", vehicle).isEmpty(),
        "Already parked");
    var type = Rules.Vehicle.valueOf((String) v.get("category"));
    for (String category : type.types) {
      var free =
          s.rows(
              """
              SELECT b.id FROM parking_slots b JOIN parking_floors f ON b.floor_id=f.id
              WHERE f.location_id=? AND b.status='AVAILABLE' AND b.category=? AND b.manual_hold=0
              ORDER BY f.level_no,b.code LIMIT 1 FOR UPDATE
              """,
              location,
              category);
      if (free.isEmpty()) continue;
      long slot = id(free.getFirst(), "id");
      var now = clock.instant();
      String code = UUID.randomUUID().toString();
      long ticket =
          s.insert(
              """
INSERT INTO parking_tickets(vehicle_id,slot_id,ticket_code,entry_key,entered_at,hourly_rate)
VALUES(?,?,?,?,?,?)
""",
              vehicle,
              slot,
              code,
              request.toString(),
              Timestamp.from(now),
              type.rate);
      change(slot, "OCCUPIED", false, now);
      s.event(slot, null, a.id, ticket, "TICKET", now, "AVAILABLE", "OCCUPIED", "APPLIED", "Entry");
      return s.one(HISTORY + " WHERE t.id=?", ticket);
    }
    throw new ResponseStatusException(CONFLICT, "No suitable space available");
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Object exit(Account a, UUID code, UUID request, boolean fail) {
    var t =
        s.one(
            """
            SELECT t.*,v.owner_id FROM parking_tickets t JOIN vehicles v ON t.vehicle_id=v.id
            WHERE t.ticket_code=? FOR UPDATE
            """,
            code.toString());
    authorize(a, t);
    long ticket = id(t, "id"), slot = id(t, "slot_id");
    var prior =
        s.rows(
            "SELECT * FROM payments WHERE request_key=? AND ticket_id=?",
            request.toString(),
            ticket);
    if (!prior.isEmpty()) return receipt(ticket, request);
    check(t.get("exited_at") == null, "Ticket already closed");
    s.one("SELECT id FROM parking_slots WHERE id=? FOR UPDATE", slot);
    var now = clock.instant();
    var amount = Rules.fee(instant(t.get("entered_at")), now, (BigDecimal) t.get("hourly_rate"));
    s.update(
        "INSERT INTO payments(ticket_id,request_key,amount,status,attempted_at) VALUES(?,?,?,?,?)",
        ticket,
        request.toString(),
        amount,
        fail ? "FAILED" : "SUCCESS",
        Timestamp.from(now));
    if (!fail) {
      s.update(
          "UPDATE parking_tickets SET exited_at=?,fee=? WHERE id=?",
          Timestamp.from(now),
          amount,
          ticket);
      change(slot, "AVAILABLE", false, now);
      s.event(
          slot, null, a.id, ticket, "TICKET", now, "OCCUPIED", "AVAILABLE", "APPLIED", "Paid exit");
    }
    return receipt(ticket, request);
  }

  Object receipt(long id, UUID key) {
    return s.one(
        """
        SELECT t.ticket_code,t.entered_at,t.exited_at,p.amount,p.status,p.attempted_at,
        TIMESTAMPDIFF(SECOND,t.entered_at,p.attempted_at) AS duration_seconds
        FROM payments p JOIN parking_tickets t ON p.ticket_id=t.id WHERE t.id=? AND p.request_key=?
        """,
        id,
        key.toString());
  }

  void change(long slot, String state, boolean hold, Instant now) {
    s.update(
        "UPDATE parking_slots SET status=?,manual_hold=?,version=version+1,changed_at=? WHERE id=?",
        state,
        hold,
        Timestamp.from(now),
        slot);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void manual(Account a, long slot, Rules.State state) {
    var old = s.one("SELECT * FROM parking_slots WHERE id=? FOR UPDATE", slot);
    check(
        s.rows("SELECT id FROM parking_tickets WHERE active_slot_id=?", slot).isEmpty(),
        "Resolve the active ticket first");
    var now = clock.instant();
    change(slot, state.name(), state != Rules.State.AVAILABLE, now);
    s.event(
        slot,
        null,
        a.id,
        null,
        "MANUAL",
        now,
        (String) old.get("status"),
        state.name(),
        "APPLIED",
        "Admin change");
  }
}
