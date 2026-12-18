package in.smartpark;

import static in.smartpark.AiClient.valid;
import static in.smartpark.Store.*;

import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
class DemandApi {
  final Store s;
  final AiClient ai;
  final ParkingApi parking;
  final Clock clock;
  static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

  DemandApi(Store s, AiClient ai, ParkingApi parking, Clock clock) {
    this.s = s;
    this.ai = ai;
    this.parking = parking;
    this.clock = clock;
  }

  @GetMapping("/model-performance")
  Object metrics() {
    return ai.call(ai.demand + "/metrics", null);
  }

  @PostMapping("/predictions")
  Object forecast(@RequestParam long locationId) {
    var current = parking.status(locationId);
    long capacity = id(current, "total") - id(current, "closed");
    ParkingService.check(capacity > 0, "No usable capacity");
    Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    Instant target = now.plusSeconds(3600);
    var input =
        Map.of(
            "locationId",
            locationId,
            "capacity",
            capacity,
            "occupied",
            id(current, "occupied"),
            "issued",
            now.atZone(ZONE).toOffsetDateTime().toString());
    var out = ai.call(ai.demand + "/predict", input);
    valid(
        out.path("locationId").isIntegralNumber() && out.path("locationId").asLong() == locationId);
    valid(out.path("predictedVehicles").isInt());
    int count = out.get("predictedVehicles").asInt();
    String version = out.path("version").asText("");
    valid(count >= 0 && count <= capacity && version.matches("[a-z]+-[a-f0-9]{12}"));
    try {
      valid(Instant.parse(out.path("target").asText()).equals(target));
    } catch (DateTimeException e) {
      valid(false);
    }
    s.update(
        """
INSERT INTO parking_demand_predictions(location_id,issued_at,target_at,predicted_count,capacity,model_version)
VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
""",
        locationId,
        Timestamp.from(now),
        Timestamp.from(target),
        count,
        capacity,
        version);
    double percent = count * 100.0 / capacity;
    return Map.of(
        "predictionWindow",
        "NEXT_HOUR",
        "locationId",
        locationId,
        "target",
        target,
        "predictedVehicles",
        count,
        "predictedOccupancy",
        Math.round(percent * 10) / 10.0,
        "demandLevel",
        percent < 50 ? "LOW" : percent < 80 ? "MEDIUM" : "HIGH",
        "source",
        out.path("source").asText("unknown"),
        "version",
        version);
  }

  @GetMapping("/predictions")
  Object history(@RequestParam long locationId) {
    return s.rows(
        """
        SELECT p.*,IF(p.target_at>UTC_TIMESTAMP(6),NULL,(
        SELECT COUNT(*) FROM parking_slots b JOIN parking_floors f ON f.id=b.floor_id
        WHERE f.location_id=p.location_id AND b.created_at<=p.target_at AND
          (SELECT e.proposed_state FROM occupancy_events e
           WHERE e.slot_id=b.id AND e.decision='APPLIED' AND e.recorded_at<=p.target_at
           ORDER BY e.recorded_at DESC,e.id DESC LIMIT 1)='OCCUPIED')) AS actual
        FROM parking_demand_predictions p WHERE p.location_id=? ORDER BY p.id DESC LIMIT 60
        """,
        locationId);
  }

  // Replay accepted transitions in order to reconstruct historical snapshots.
  @GetMapping("/snapshots")
  Object snapshots(@RequestParam long locationId, @RequestParam(defaultValue = "28") int days) {
    if (days < 1 || days > 180) throw new IllegalArgumentException("Choose between 1 and 180 days");
    var end = clock.instant().atZone(ZONE).truncatedTo(ChronoUnit.HOURS);
    var events =
        s.rows(
            """
            SELECT b.id AS slot_id,b.created_at AS moment,'AVAILABLE' AS state,0 AS seq
            FROM parking_slots b JOIN parking_floors f ON b.floor_id=f.id WHERE f.location_id=?
            UNION ALL
            SELECT e.slot_id,e.recorded_at,e.proposed_state,e.id FROM occupancy_events e
            JOIN parking_slots b ON e.slot_id=b.id JOIN parking_floors f ON b.floor_id=f.id
            WHERE f.location_id=? AND e.decision='APPLIED'
            ORDER BY moment,seq
            """,
            locationId,
            locationId);
    var states = new HashMap<Long, String>();
    var rows = new ArrayList<Map<String, Object>>();
    int cursor = 0;
    for (var at = end.minusDays(days); !at.isAfter(end); at = at.plusHours(1)) {
      while (cursor < events.size()
          && !instant(events.get(cursor).get("moment")).isAfter(at.toInstant())) {
        var event = events.get(cursor++);
        states.put(id(event, "slot_id"), event.get("state").toString());
      }
      int capacity = states.size() - Collections.frequency(states.values(), "OUT_OF_SERVICE");
      if (capacity > 0)
        rows.add(
            Map.of(
                "timestamp",
                at.toLocalDateTime().toString(),
                "capacity",
                capacity,
                "occupied",
                Collections.frequency(states.values(), "OCCUPIED")));
    }
    return rows;
  }
}
