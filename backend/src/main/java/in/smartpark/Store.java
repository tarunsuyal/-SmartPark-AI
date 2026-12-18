package in.smartpark;

import static org.springframework.http.HttpStatus.*;

import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class Store {
  final JdbcTemplate db;

  int update(String sql, Object... args) {
    return db.update(sql, args);
  }

  Store(JdbcTemplate db) {
    this.db = db;
  }

  List<Map<String, Object>> rows(String sql, Object... args) {
    return db.queryForList(sql, args);
  }

  Map<String, Object> one(String sql, Object... args) {
    return rows(sql, args).stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Record not found"));
  }

  long insert(String sql, Object... args) {
    var keys = new GeneratedKeyHolder();
    db.update(
        c -> {
          var ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
          return ps;
        },
        keys);
    return Objects.requireNonNull(keys.getKey()).longValue();
  }

  static long id(Map<String, Object> row, String field) {
    return ((Number) row.get(field)).longValue();
  }

  static Instant instant(Object value) {
    return value instanceof Timestamp t
        ? t.toInstant()
        : ((LocalDateTime) value).toInstant(ZoneOffset.UTC);
  }

  void event(
      long slot,
      Long run,
      Long actor,
      Long ticket,
      String source,
      Instant time,
      String old,
      String next,
      String decision,
      String reason) {
    db.update(
        """
        INSERT INTO occupancy_events(slot_id,run_id,actor_id,ticket_id,source,observed_at,
          prior_state,proposed_state,decision,reason,event_key) VALUES(?,?,?,?,?,?,?,?,?,?,?)
        """,
        slot,
        run,
        actor,
        ticket,
        source,
        Timestamp.from(time),
        old,
        next,
        decision,
        reason,
        run == null ? UUID.randomUUID().toString() : "camera-" + run + "-" + slot);
  }
}
