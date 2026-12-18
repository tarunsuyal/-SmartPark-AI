package in.smartpark;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class VisionValidationTest {
  @Test
  void rejectsInventedOccupancyAndInvalidBoxes() throws Exception {
    var mapper = new ObjectMapper();
    var data =
        mapper.readTree(
            """
            {"model":"yolo11n.pt","samples":[{"states":{"4":"OCCUPIED"},
             "vehicles":[{"vehicleType":"CAR","confidence":0.92,"box":[0.1,0.2,0.5,0.7]}]}]}
            """);
    List<Map<String, Object>> slots = List.of(Map.of("slotId", 4L));
    VisionApi.validateSamples(data, slots);
    for (String bad :
        List.of(
            data.toString().replace("0.92", "1.8"),
            data.toString().replace("0.5", "0.04"),
            data.toString().replace("0.92", "0.3"),
            data.toString().replace("OCCUPIED", "RESERVED")))
      assertThrows(
          ResponseStatusException.class,
          () -> VisionApi.validateSamples(mapper.readTree(bad), slots));
  }
}
