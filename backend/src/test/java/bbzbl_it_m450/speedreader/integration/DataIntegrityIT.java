package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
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

    @Test
    @DisplayName("T-024 Daten kommen unverändert zurück")
    void dataComesBackUnchanged() {
        // Vorbedingung: ein Benutzer
        User user = createUser();

        // Schritt 1: Text mit Umlauten und Emoji und 100 000 Wörtern speichern
        String content = "Grüezi Zürich – ß 📚" + " wort".repeat(99_995);   // 5 + 99 995 = 100 000 Wörter
        Text text = texts.save(Text.builder().title("Grüezi Zürich – ß 📚").content(content).wordCount(100_000).build());

        // Schritt 2: Session mit festem Datum speichern (bis auf die Mikrosekunde)
        LocalDateTime date = LocalDateTime.of(2026, 12, 1, 10, 15, 30, 123_456_000);
        ReadingSession session = sessions.save(ReadingSession.builder()
                .user(user).text(text)
                .wpm(300).wordsRead(50).durationSeconds(120)
                .date(date)
                .build());

        // Schritt 3: Text und Session neu aus der Datenbank laden
        Text loadedText = texts.findById(text.getId()).orElseThrow();
        ReadingSession loadedSession = sessions.findById(session.getId()).orElseThrow();

        // Inhalt Zeichen für Zeichen gleich, Länge gleich, Datum ohne Verschiebung
        assertThat(loadedText.getTitle()).isEqualTo("Grüezi Zürich – ß 📚");
        assertThat(loadedText.getContent()).hasSameSizeAs(content).isEqualTo(content);
        assertThat(loadedText.getContent().split(" ")).hasSize(100_000);
        assertThat(loadedSession.getDate()).isEqualTo(date);
    }

    // Known defect, deliberately not fixed (teacher: test and explain only). The red run is commit 9ad076b
    // and docs/testkonzept/screenshots/T-025.png. Remove @Disabled to see it fail again.
    @Test
    @Disabled("T-025: bekannter Mangel, Klasse 2, nicht behoben – siehe Testkonzept 5.3")
    @DisplayName("T-025 Ungültige Werte direkt in der DB")
    void invalidValuesWrittenPastTheApplicationAreRejected() {
        // Vorbedingung: ein Benutzer und ein Text
        User user = createUser();
        Text text = createText(100);

        // Schritt 1: per SQL eine Session mit comprehension_score = 150 und wpm = 5 einfügen (an der Anwendung vorbei)
        // Fachliche Grenzen (WpmLimits, ReadingSessionService): WPM 60–1500, Score 0–100
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO reading_sessions (user_id, text_id, wpm, words_read, duration_seconds, comprehension_score) VALUES (?, ?, ?, ?, ?, ?)",
                user.getId(), text.getId(), 5, 50, 120, 150))
                .isInstanceOf(DataAccessException.class);

        // Schritt 2: reading_sessions enthält 0 Zeilen
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reading_sessions", Integer.class)).isZero();
    }
}
