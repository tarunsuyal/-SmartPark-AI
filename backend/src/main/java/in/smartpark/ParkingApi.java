package in.smartpark;

import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class ParkingApi {
  final Store s;
  final ParkingService parking;
  final Identity identity;

  ParkingApi(Store s, ParkingService parking, Identity identity) {
    this.s = s;
    this.parking = parking;
    this.identity = identity;
  }

  record NewVehicle(@NotBlank @Size(max = 24) String plate, @NotNull Rules.Vehicle category) {}

  record Entry(@Positive long locationId, @Positive long vehicleId, @NotNull UUID requestKey) {}

  record Exit(@NotNull UUID ticketCode, @NotNull UUID requestKey, boolean simulateFailure) {}

  record Location(
      @NotBlank @Size(max = 120) String name, @NotBlank @Size(max = 255) String address) {}

  record Floor(@Positive long locationId, int level, @NotBlank @Size(max = 40) String label) {}

  record Slot(
      @Positive long floorId,
      @Pattern(regexp = "[A-Za-z0-9-]{1,24}") @NotBlank String code,
      @NotNull Rules.Size category) {}

  record Update(@NotNull Rules.State status) {}

  @GetMapping("/vehicles")
  Object vehicles(Principal p) {
    var a = identity.user(p);
    return a.admin()
        ? s.rows("SELECT * FROM vehicles ORDER BY id DESC")
        : s.rows("SELECT * FROM vehicles WHERE owner_id=? ORDER BY id DESC", a.id);
  }

  @PostMapping("/vehicles")
  @ResponseStatus(CREATED)
  Object create(Principal p, @Valid @RequestBody NewVehicle v) {
    return Map.of(
        "id",
        s.insert(
            "INSERT INTO vehicles(owner_id,plate_key,category) VALUES(?,?,?)",
            identity.user(p).id,
            Rules.plate(v.plate),
            v.category.name()));
  }

  @PostMapping("/parking/entry")
  @ResponseStatus(CREATED)
  Object enter(Principal p, @Valid @RequestBody Entry e) {
    return parking.enter(identity.user(p), e.locationId, e.vehicleId, e.requestKey);
  }

  @PostMapping("/parking/exit")
  Object exit(Principal p, @Valid @RequestBody Exit e) {
    return parking.exit(identity.user(p), e.ticketCode, e.requestKey, e.simulateFailure);
  }

  @GetMapping("/parking/history")
  Object history(
      Principal p,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "false") boolean active,
      @RequestParam(defaultValue = "0") int page) {
    var a = identity.user(p);
    String filter = "%" + search.strip() + "%";
    return s.rows(
        ParkingService.HISTORY
            + """
            WHERE (? OR v.owner_id=?) AND (?=0 OR t.exited_at IS NULL)
            AND (v.plate_key LIKE ? OR t.ticket_code LIKE ? OR b.code LIKE ?)
            ORDER BY t.entered_at DESC,t.id DESC LIMIT 50 OFFSET ?
            """,
        a.admin(),
        a.id,
        active,
        filter,
        filter,
        filter,
        50L * Math.max(0, page));
  }

  @GetMapping("/parking/locations")
  Object locations() {
    return s.rows("SELECT * FROM parking_locations ORDER BY id");
  }

  @GetMapping("/parking/floors")
  Object floors(@RequestParam long locationId) {
    return s.rows("SELECT * FROM parking_floors WHERE location_id=? ORDER BY level_no", locationId);
  }

  @GetMapping("/parking/slots")
  Object slots(@RequestParam long locationId) {
    return s.rows(
        """
        SELECT s.*,f.label FROM parking_slots s JOIN parking_floors f ON s.floor_id=f.id
        WHERE f.location_id=? ORDER BY f.level_no,s.code
        """,
        locationId);
  }

  @GetMapping("/parking/status")
  Map<String, Object> status(@RequestParam long locationId) {
    return s.one(
        """
SELECT COUNT(*) AS total,COUNT(IF(status='OCCUPIED',1,NULL)) AS occupied,
COUNT(IF(status='AVAILABLE',1,NULL)) AS available,COUNT(IF(status='RESERVED',1,NULL)) AS reserved,
COUNT(IF(status='OUT_OF_SERVICE',1,NULL)) AS closed,
ROUND(100*COUNT(IF(status='OCCUPIED',1,NULL))/NULLIF(COUNT(IF(status<>'OUT_OF_SERVICE',1,NULL)),0),1) AS occupancy
FROM parking_slots s JOIN parking_floors f ON s.floor_id=f.id WHERE f.location_id=?
""",
        locationId);
  }

  @PostMapping("/admin/locations")
  @ResponseStatus(CREATED)
  Object add(@RequestBody @Valid Location l) {
    return Map.of(
        "id",
        s.insert(
            "INSERT INTO parking_locations(name,address) VALUES(?,?)",
            l.name.strip(),
            l.address.strip()));
  }

  @PostMapping("/admin/floors")
  @ResponseStatus(CREATED)
  Object add(@RequestBody @Valid Floor f) {
    return Map.of(
        "id",
        s.insert(
            "INSERT INTO parking_floors(location_id,level_no,label) VALUES(?,?,?)",
            f.locationId,
            f.level,
            f.label));
  }

  @PostMapping("/admin/slots")
  @ResponseStatus(CREATED)
  Object add(@RequestBody @Valid Slot b) {
    return Map.of(
        "id",
        s.insert(
            "INSERT INTO parking_slots(floor_id,code,category) VALUES(?,?,?)",
            b.floorId,
            b.code.toUpperCase(Locale.ROOT),
            b.category.name()));
  }

  @PatchMapping("/admin/slots/{slot}")
  @ResponseStatus(NO_CONTENT)
  void edit(Principal p, @PathVariable long slot, @Valid @RequestBody Update u) {
    parking.manual(identity.user(p), slot, u.status);
  }

  @GetMapping("/admin/dashboard")
  Object dashboard(@RequestParam long locationId) {
    String from =
        """
        FROM parking_tickets t JOIN parking_slots s ON t.slot_id=s.id
        JOIN parking_floors f ON s.floor_id=f.id WHERE f.location_id=?
        """;
    var data = status(locationId);
    data.putAll(
        s.one(
            """
SELECT COUNT(IF(exited_at IS NULL,1,NULL)) AS active,
COALESCE(SUM(fee),0) AS revenue,COALESCE(ROUND(AVG(TIMESTAMPDIFF(SECOND,entered_at,exited_at))/60,1),0) AS minutes
"""
                + from,
            locationId));
    data.put(
        "daily",
        s.rows(
            """
SELECT DATE(entered_at+INTERVAL 330 MINUTE) AS day,COUNT(*) AS entries,COALESCE(SUM(fee),0) AS revenue
"""
                + from
                + " GROUP BY day ORDER BY day DESC LIMIT 30",
            locationId));
    data.put(
        "hours",
        s.rows(
            "SELECT HOUR(entered_at+INTERVAL 330 MINUTE) AS hr,COUNT(*) AS entries "
                + from
                + " GROUP BY hr ORDER BY entries DESC,hr",
            locationId));
    data.put(
        "vision",
        s.one(
            """
SELECT COUNT(*) AS runs,COALESCE(SUM(r.applied),0) AS processed,MAX(IF(r.applied,r.received_at,NULL)) AS last_update
FROM detection_runs r JOIN camera_sources c ON c.id=r.camera_id JOIN parking_floors f ON f.id=c.floor_id
WHERE f.location_id=?
""",
            locationId));
    return data;
  }
}
