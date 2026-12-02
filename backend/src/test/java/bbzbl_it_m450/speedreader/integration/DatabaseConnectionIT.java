package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;

import com.zaxxer.hikari.HikariDataSource;

import bbzbl_it_m450.speedreader.SpeedreaderApplication;
import bbzbl_it_m450.speedreader.model.User;
import bbzbl_it_m450.speedreader.repository.UserRepository;

/**
 * Focus area 1 – Datenbankverbindung (T-001 … T-005), docs/PLAN-LB2.md §5.1.
 */
class DatabaseConnectionIT extends AbstractMySqlIT {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Test
    @DisplayName("T-001 Erfolgreiche Verbindung zur DB")
    void connectsToDatabase() {
        assertThat(jdbc.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT VERSION()", String.class)).startsWith("9.7");

        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean().getTotalConnections()).isPositive();
    }

    @Test
    @DisplayName("T-002 Schema wird beim Start erstellt")
    void schemaIsCreatedOnStartup() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                Integer.class)).isEqualTo(1);

        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class);
        assertThat(tables).contains("users", "texts", "reading_sessions", "bookmarks");

        // The context only starts if Hibernate's validation found the schema matching the entities.
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    @DisplayName("T-003 Falsche Zugangsdaten")
    void wrongPasswordStopsStartup() {
        Exception ex = assertThrows(Exception.class,
                () -> startApp(MYSQL.getJdbcUrl(), MYSQL.getUsername(), "wrong-password").close());

        assertThat(ex).rootCause().hasMessageContaining("Access denied for user");
    }

    @Test
    @DisplayName("T-004 DB nicht erreichbar")
    void unreachableDatabaseStopsStartupFast() {
        // Port 1: nothing listens there, the connection is refused.
        Exception ex = assertTimeoutPreemptively(Duration.ofSeconds(30),
                () -> assertThrows(Exception.class,
                        () -> startApp("jdbc:mysql://localhost:1/speedreader", "speedreader", "speedreader").close()));

        assertThat(ex).rootCause().hasMessageContaining("Connection refused");
    }

    @Test
    @DisplayName("T-005 Unerwarteter DB-Ausfall und Wiederverbindung")
    void survivesOutageAndReconnects() {
        // Own container: pausing the shared one would break every other IT class.
        try (MySQLContainer<?> db = new MySQLContainer<>("mysql:9.7").withConfigurationOverride("mysql-conf")) {
            db.start();
            try (ConfigurableApplicationContext app = startApp(db.getJdbcUrl(), db.getUsername(), db.getPassword())) {
                UserRepository appUsers = app.getBean(UserRepository.class);
                JdbcTemplate appJdbc = app.getBean(JdbcTemplate.class);
                User saved = appUsers.save(User.builder().username("outage").email("outage@example.com").build());

                // 1. outage (pause keeps the port, stop/start would change it)
                db.getDockerClient().pauseContainerCmd(db.getContainerId()).exec();
                try {
                    // 2. query during the outage: a clear error within the timeout, no hanging
                    assertTimeoutPreemptively(Duration.ofSeconds(15),
                            () -> assertThrows(DataAccessException.class,
                                    () -> appJdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)));
                } finally {
                    // 3. database is back
                    db.getDockerClient().unpauseContainerCmd(db.getContainerId()).exec();
                }

                // 4. same application, no restart: works again, data unchanged
                assertThat(appJdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(1);
                assertThat(appUsers.findById(saved.getId())).get()
                        .extracting(User::getUsername).isEqualTo("outage");
            }
        }
    }

    /** Starts a second, independent application against the given database. */
    private static ConfigurableApplicationContext startApp(String url, String user, String password) {
        // Command-line args, because they win over application.properties (builder.properties() would not).
        return new SpringApplicationBuilder(SpeedreaderApplication.class).run(
                "--spring.profiles.active=test",
                "--spring.main.web-application-type=none",
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + password);
    }
}
