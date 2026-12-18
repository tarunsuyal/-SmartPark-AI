package in.smartpark;

import static in.smartpark.AiClient.valid;
import static in.smartpark.ParkingService.check;
import static in.smartpark.Store.*;
import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/ai")
class VisionApi {
  final Store s;
  final AiClient ai;
  final ParkingService parking;
  final TransactionTemplate tx;
  final Clock clock;

  VisionApi(Store s, AiClient ai, ParkingService parking, TransactionTemplate tx, Clock clock) {
    this.s = s;
    this.ai = ai;
    this.parking = parking;
    this.tx = tx;
    this.clock = clock;
  }

  record Camera(@Positive long floorId, @Size(max = 40) @NotBlank String code) {}

  record Region(
      @Positive long slotId, @NotNull @Size(min = 3, max = 16) List<List<Double>> polygon) {}

  record Apply(@Positive long runId) {}

  @GetMapping("/cameras")
  Object cameras(@RequestParam long locationId) {
    return s.rows(
        "SELECT c.* FROM camera_sources c JOIN parking_floors f ON f.id=c.floor_id WHERE"
            + " f.location_id=? ORDER BY c.id",
        locationId);
  }

  @GetMapping("/health")
  Object health() {
    return ai.call(ai.vision + "/health", null);
  }

  @PostMapping("/cameras")
  Object create(@RequestBody @Valid Camera c) {
    return Map.of(
        "id", s.insert("INSERT INTO camera_sources(floor_id,code) VALUES(?,?)", c.floorId, c.code));
  }

  @GetMapping("/cameras/{camera}/regions")
  Object regions(@PathVariable long camera) {
    var c = s.one("SELECT * FROM camera_sources WHERE id=?", camera);
    return layout(camera, id(c, "config_version"));
  }

  List<Map<String, Object>> layout(long camera, long version) {
    return s
        .rows(
            "SELECT slot_id,polygon FROM camera_regions WHERE camera_id=? AND config_version=?"
                + " ORDER BY slot_id",
            camera,
            version)
        .stream()
        .map(
            row ->
                Map.of(
                    "slotId",
                    row.get("slot_id"),
                    "polygon",
                    (Object) ai.parse(row.get("polygon").toString())))
        .toList();
  }

  @PutMapping("/cameras/{camera}/regions")
  Object configure(@PathVariable long camera, @RequestBody List<Region> regions) {
    if (regions.isEmpty() || regions.size() > 100 || regions.stream().anyMatch(Objects::isNull))
      throw new IllegalArgumentException("Use 1–100 regions");
    var checked = ai.call(ai.vision + "/regions", regions);
    valid(checked.path("count").asInt() == regions.size());
    return tx.execute(
        status -> {
          var c = s.one("SELECT * FROM camera_sources WHERE id=? FOR UPDATE", camera);
          long version = id(c, "config_version") + 1;
          for (var r : regions) {
            s.one(
                "SELECT id FROM parking_slots WHERE id=? AND floor_id=?",
                r.slotId,
                c.get("floor_id"));
            s.update(
                "INSERT INTO camera_regions(camera_id,slot_id,config_version,polygon)"
                    + " VALUES(?,?,?,?)",
                camera,
                r.slotId,
                version,
                ai.json(r.polygon));
          }
          s.update("UPDATE camera_sources SET config_version=? WHERE id=?", version, camera);
          return Map.of("version", version);
        });
  }

  static void validateSamples(JsonNode data, List<Map<String, Object>> regions) {
    var samples = data.path("samples");
    valid(
        samples.isArray()
            && samples.size() >= 1
            && samples.size() <= 6
            && "yolo11n.pt".equals(data.path("model").asText()));
    for (JsonNode frame : samples) {
      JsonNode vehicles = frame.path("vehicles"), states = frame.path("states");
      valid(
          vehicles.isArray()
              && vehicles.size() <= 100
              && states.isObject()
              && states.size() == regions.size());
      int occupied = 0, confident = 0;
      for (var v : vehicles) {
        valid(Set.of("CAR", "MOTORCYCLE", "BUS", "TRUCK").contains(v.path("vehicleType").asText()));
        double conf = v.path("confidence").asDouble(-1);
        valid(v.path("confidence").isNumber() && conf >= .25 && conf <= 1);
        if (conf >= .55) confident++;
        var b = v.path("box");
        valid(b.isArray() && b.size() == 4);
        for (var n : b) valid(n.isNumber() && n.asDouble() >= 0 && n.asDouble() <= 1);
        valid(
            b.get(0).asDouble() < b.get(2).asDouble() && b.get(1).asDouble() < b.get(3).asDouble());
      }
      for (var r : regions) {
        String state = states.path(r.get("slotId").toString()).asText();
        valid(Set.of("OCCUPIED", "AVAILABLE", "REVIEW").contains(state));
        if (state.equals("OCCUPIED")) occupied++;
      }
      valid(occupied <= confident);
    }
  }

  @PostMapping("/vehicle-detection")
  Object detect(
      @RequestParam long cameraId,
      @RequestParam Instant capturedAt,
      @RequestParam MultipartFile file)
      throws Exception {
    Instant now = clock.instant();
    if (capturedAt.isAfter(now.plusSeconds(5)))
      throw new IllegalArgumentException("Future capture time");
    var camera = s.one("SELECT * FROM camera_sources WHERE id=? AND enabled=1", cameraId);
    long version = id(camera, "config_version");
    var regions = layout(cameraId, version);
    byte[] bytes = file.getBytes();
    if (bytes.length < 12 || bytes.length > 15 * 1024 * 1024)
      throw new IllegalArgumentException("Invalid file size");
    boolean mp4 = bytes[4] == 'f' && bytes[5] == 't' && bytes[6] == 'y' && bytes[7] == 'p';
    boolean png = bytes[0] == (byte) 137 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
    boolean jpg = bytes[0] == (byte) 255 && bytes[1] == (byte) 216 && bytes[2] == (byte) 255;
    if (!(mp4 || jpg || png))
      throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE, "Use MP4, JPEG or PNG");
    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    check(
        s.rows("SELECT id FROM detection_runs WHERE camera_id=? AND frame_key=?", cameraId, hash)
            .isEmpty(),
        "This media has been processed already");
    var parts = new LinkedMultiValueMap<String, Object>();
    parts.add(
        "file",
        new ByteArrayResource(bytes) {
          public String getFilename() {
            return mp4 ? "clip.mp4" : png ? "frame.png" : "frame.jpg";
          }
        });
    parts.add("regions", ai.json(regions));
    var result = (ObjectNode) ai.call(ai.vision + "/detect", parts);
    validateSamples(result, regions);
    valid(mp4 || result.path("samples").size() == 1);
    JsonNode preview = result.remove("preview");
    var last = result.path("samples").get(result.path("samples").size() - 1).get("vehicles");
    result.set("detectedVehicles", last);
    result.put("totalVehicles", last.size());
    long run =
        s.insert(
            """
INSERT INTO detection_runs(camera_id,frame_key,captured_at,received_at,config_version,model,detections)
VALUES(?,?,?,?,?,?,?)
""",
            cameraId,
            hash,
            Timestamp.from(capturedAt),
            Timestamp.from(clock.instant()),
            version,
            result.path("model").asText(),
            ai.json(result));
    result.put("runId", run);
    result.set("preview", preview);
    return result;
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  @PostMapping("/occupancy-update")
  public Object apply(@RequestBody @Valid Apply a) {
    var run = s.one("SELECT * FROM detection_runs WHERE id=? AND applied=0 FOR UPDATE", a.runId);
    long cam = id(run, "camera_id"), version = id(run, "config_version");
    var c = s.one("SELECT * FROM camera_sources WHERE id=? AND enabled=1 FOR UPDATE", cam);
    check(version == id(c, "config_version"), "Camera layout has changed");
    Instant time = instant(run.get("captured_at"));
    check(
        !time.isBefore(clock.instant().minusSeconds(120)) && !time.isAfter(clock.instant()),
        "Capture must be within the last two minutes");
    check(
        s.rows(
                "SELECT id FROM detection_runs WHERE camera_id=? AND applied=1 AND captured_at>=?",
                cam,
                Timestamp.from(time))
            .isEmpty(),
        "A newer update exists");
    var regions = layout(cam, version);
    check(!regions.isEmpty(), "Calibrate this camera first");
    JsonNode data = ai.parse(run.get("detections").toString());
    validateSamples(data, regions);
    var samples = data.get("samples");
    check(
        samples.size() >= 3,
        "Use a video with at least three frames. Single images are preview only.");
    for (var region : regions) {
      long slot = id(region, "slotId");
      var b = s.one("SELECT * FROM parking_slots WHERE id=? FOR UPDATE", slot);
      String current = b.get("status").toString(), key = String.valueOf(slot);
      String proposed = samples.get(0).path("states").path(key).asText();
      boolean stable = !proposed.equals("REVIEW");
      for (var sample : samples)
        stable &= proposed.equals(sample.path("states").path(key).asText());
      String reason = "Consistent observations", decision = "APPLIED";
      if (!stable) {
        decision = "REVIEW";
        reason = "Uncertain match";
      } else if (!time.isAfter(instant(b.get("changed_at")))
          || !s.rows(
                  "SELECT id FROM occupancy_events WHERE slot_id=? AND decision='APPLIED' AND"
                      + " observed_at>=? LIMIT 1",
                  slot,
                  Timestamp.from(time))
              .isEmpty()) {
        decision = "REJECTED";
        reason = "More recent change";
      } else if (Boolean.TRUE.equals(b.get("manual_hold"))
          || "1".equals(String.valueOf(b.get("manual_hold")))
          || Set.of("RESERVED", "OUT_OF_SERVICE").contains(current)
          || !s.rows("SELECT id FROM parking_tickets WHERE active_slot_id=?", slot).isEmpty()) {
        decision = "REJECTED";
        reason = "Protected by ticket or manual state";
      } else if (!current.equals(proposed)) parking.change(slot, proposed, false, clock.instant());
      s.event(slot, a.runId, null, null, "CAMERA", time, current, proposed, decision, reason);
    }
    s.update("UPDATE detection_runs SET applied=1 WHERE id=?", a.runId);
    return s.rows(
        "SELECT slot_id,proposed_state,decision,reason FROM occupancy_events WHERE run_id=?",
        a.runId);
  }

  @GetMapping("/detection-history")
  Object history(@RequestParam long cameraId) {
    return s.rows(
        """
SELECT id,captured_at,received_at,model,applied,JSON_EXTRACT(detections,'$.totalVehicles') AS vehicles
FROM detection_runs WHERE camera_id=? ORDER BY id DESC LIMIT 30
""",
        cameraId);
  }
}
