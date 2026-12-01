package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import bbzbl_it_m450.speedreader.model.Text;

/**
 * LB2 focus area 3: Datenintegrität (person C).
 * Test cases T-021 … T-025 → docs/PLAN-LB2.md §5.3, docs/testkonzept/datenintegritaet.md.
 */
class DataIntegrityIT extends AbstractMySqlIT {

    @Test
    @DisplayName("T-021 Fremdschlüssel: Session ohne gültigen User")
    void sessionWithoutValidUserIsRejected() {
        // Vorbedingung: nur ein Text in der DB, kein Benutzer
        Text text = createText(100);

        // Schritt 1: per SQL eine Session mit user_id = 999 einfügen
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO reading_sessions (user_id, text_id, wpm, words_read, duration_seconds) VALUES (?, ?, ?, ?, ?)",
                999L, text.getId(), 300, 50, 120))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_reading_sessions_user");

        // Schritt 2: reading_sessions enthält 0 Zeilen
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reading_sessions", Integer.class)).isZero();
    }
}
