package in.smartpark;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

@Entity
@Table(name = "users")
class Account {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  Long id;

  String name, email, passwordHash, role;

  protected Account() {}

  Account(String name, String email, String hash, String role) {
    this.name = name.strip();
    this.email = email;
    this.passwordHash = hash;
    this.role = role;
  }

  boolean admin() {
    return role.equals("ADMIN");
  }

  Map<String, Object> view() {
    return Map.of("id", id, "name", name, "email", email, "role", role);
  }
}

interface Accounts extends JpaRepository<Account, Long> {
  Optional<Account> findByEmail(String email);
}
