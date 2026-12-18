package in.smartpark;

import com.fasterxml.jackson.databind.*;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

@Component
class AiClient {
  final String vision, demand;
  private final String key;
  private final ObjectMapper mapper;

  AiClient(
      @Value("${app.vision}") String vision,
      @Value("${app.demand}") String demand,
      @Value("${app.ai-key}") String key,
      ObjectMapper mapper) {
    this.vision = vision;
    this.demand = demand;
    this.key = key;
    this.mapper = mapper;
  }

  JsonNode call(String url, Object payload) {
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(3));
    factory.setReadTimeout(Duration.ofSeconds(url.endsWith("/detect") ? 60 : 6));
    var client =
        RestClient.builder().requestFactory(factory).defaultHeader("X-AI-Key", key).build();
    try {
      JsonNode result =
          payload == null
              ? client.get().uri(url).retrieve().body(JsonNode.class)
              : client.post().uri(url).body(payload).retrieve().body(JsonNode.class);
      valid(result != null && result.isObject());
      return result;
    } catch (HttpClientErrorException ex) {
      if (ex.getStatusCode().value() == 422 || ex.getStatusCode().value() == 415)
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "Check media format, size or polygon geometry");
      throw unavailable();
    } catch (RestClientException ex) {
      throw unavailable();
    }
  }

  ResponseStatusException unavailable() {
    return new ResponseStatusException(
        HttpStatus.SERVICE_UNAVAILABLE, "AI unavailable. Manual parking remains available.");
  }

  static void valid(boolean okay) {
    if (!okay) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid AI result");
  }

  JsonNode parse(String data) {
    try {
      return mapper.readTree(data);
    } catch (Exception e) {
      throw new IllegalArgumentException("Invalid JSON");
    }
  }

  String json(Object data) {
    try {
      return mapper.writeValueAsString(data);
    } catch (Exception e) {
      throw new IllegalArgumentException("Invalid data");
    }
  }
}
