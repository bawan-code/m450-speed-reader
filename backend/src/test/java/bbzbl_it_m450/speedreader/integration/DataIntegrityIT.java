package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import bbzbl_it_m450.speedreader.model.Bookmark;
import bbzbl_it_m450.speedreader.model.ReadingSession;
import bbzbl_it_m450.speedreader.model.Text;
import bbzbl_it_m450.speedreader.model.User;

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

    @Test
    @DisplayName("T-022 User mit Sessions löschen")
    void userWithSessionsCannotBeDeleted() {
        // Vorbedingung: ein Benutzer mit einer Lesesitzung
        User user = createUser();
        Text text = createText(100);
        ReadingSession session = sessions.save(ReadingSession.builder()
                .user(user).text(text)
                .wpm(300).wordsRead(50).durationSeconds(120)
                .date(LocalDateTime.of(2026, 12, 1, 10, 0))
                .build());

        // Schritt 1: users.deleteById(userId) aufrufen
        assertThatThrownBy(() -> users.deleteById(user.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_reading_sessions_user");

        // Schritt 2: Benutzer und Sitzung sind weiterhin vorhanden
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, user.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reading_sessions WHERE id = ?", Integer.class, session.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("T-023 Eindeutiges Bookmark pro User und Text")
    void secondBookmarkForSameUserAndTextIsRejected() {
        // Vorbedingung: ein Lesezeichen für Benutzer und Text
        User user = createUser();
        Text text = createText(100);
        bookmarks.save(Bookmark.builder().user(user).text(text).wordPosition(30).build());

        // Schritt 1: ein zweites Lesezeichen für dieselbe Kombination speichern
        assertThatThrownBy(() -> bookmarks.save(Bookmark.builder().user(user).text(text).wordPosition(80).build()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_bookmarks_user_text");

        // Schritt 2: es gibt weiterhin genau 1 Lesezeichen (das erste, Position 30)
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bookmarks WHERE user_id = ? AND text_id = ?",
                Integer.class, user.getId(), text.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT word_position FROM bookmarks WHERE user_id = ? AND text_id = ?",
                Integer.class, user.getId(), text.getId())).isEqualTo(30);
    }
}
