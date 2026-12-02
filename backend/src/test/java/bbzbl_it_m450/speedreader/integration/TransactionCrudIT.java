package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import bbzbl_it_m450.speedreader.common.ResourceNotFoundException;
import bbzbl_it_m450.speedreader.model.Bookmark;
import bbzbl_it_m450.speedreader.model.ReadingSession;
import bbzbl_it_m450.speedreader.model.Text;
import bbzbl_it_m450.speedreader.model.User;
import bbzbl_it_m450.speedreader.service.ReadingSessionService;
import bbzbl_it_m450.speedreader.service.ReadingStatisticsService;
import bbzbl_it_m450.speedreader.service.dto.RecordSessionRequest;

/**
 * Focus area 2 – Transaktionen / CRUD (T-011, T-012, T-013, T-015), docs/PLAN-LB2.md §5.2.
 * T-014 (rollback) is in TransactionRollbackIT, because it replaces the BookmarkRepository with a mock.
 *
 * Every test goes through the real services and the real MySQL, and checks the result directly
 * in the tables with SQL - not only through the repository that wrote the data.
 */
class TransactionCrudIT extends AbstractMySqlIT {

    private static final int WORD_COUNT = 100;

    @Autowired
    private ReadingSessionService sessionService;

    @Autowired
    private ReadingStatisticsService statisticsService;

    private User user;
    private Text text;

    @BeforeEach
    void createUserAndText() {
        user = createUser();
        text = createText(WORD_COUNT);
    }

    @Test
    @DisplayName("T-011 Session speichern und lesen (Create / Read)")
    void createAndReadSession() {
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

        ReadingSession saved = sessionService.recordSession(request(300, 50, 120, 80));

        LocalDateTime after = LocalDateTime.now().plusSeconds(1);
        assertThat(saved.getId()).isNotNull();

        // Read through the service: every field comes back as it was written
        ReadingSession loaded = sessionService.getSession(saved.getId());
        assertThat(loaded.getWpm()).isEqualTo(300);
        assertThat(loaded.getWordsRead()).isEqualTo(50);
        assertThat(loaded.getDurationSeconds()).isEqualTo(120);
        assertThat(loaded.getComprehensionScore()).isEqualTo(80);
        assertThat(loaded.getDate()).isBetween(before, after);

        // Check the tables directly
        assertThat(countRows("reading_sessions")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT user_id FROM reading_sessions WHERE id = ?", Long.class, saved.getId()))
                .isEqualTo(user.getId());
        assertThat(jdbc.queryForObject(
                "SELECT text_id FROM reading_sessions WHERE id = ?", Long.class, saved.getId()))
                .isEqualTo(text.getId());
        assertThat(bookmarkPosition()).isEqualTo(50);
    }

    @Test
    @DisplayName("T-012 Bookmark aktualisieren (Update)")
    void updateExistingBookmark() {
        bookmarks.save(Bookmark.builder().user(user).text(text).wordPosition(30).build());

        sessionService.recordSession(request(300, 50, 120, 80));

        assertThat(bookmarkPosition()).isEqualTo(80);
        assertThat(countRows("bookmarks")).isEqualTo(1);
    }

    @Test
    @DisplayName("T-013 Session löschen (Delete)")
    void deleteOneSession() {
        ReadingSession first = sessionService.recordSession(request(300, 20, 60, null));
        ReadingSession second = sessionService.recordSession(request(320, 30, 60, null));
        assertThat(countRows("reading_sessions")).isEqualTo(2);
        assertThat(bookmarkPosition()).isEqualTo(50);

        sessionService.deleteSession(first.getId());

        assertThat(jdbc.queryForList("SELECT id FROM reading_sessions", Long.class))
                .containsExactly(second.getId());
        assertThatThrownBy(() -> sessionService.getSession(first.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(bookmarkPosition()).isEqualTo(50);
    }

    @Test
    @DisplayName("T-015 Abfragen gegen die echte DB")
    void queriesAgainstRealDatabase() {
        // 7 sessions for the user, oldest first: two old fast ones, then the five newest
        LocalDateTime start = LocalDateTime.of(2026, 11, 1, 10, 0);
        int[] wpmOldestFirst = {1000, 1000, 300, 310, 320, 330, 340};
        for (int i = 0; i < wpmOldestFirst.length; i++) {
            sessions.save(session(user, wpmOldestFirst[i], start.plusDays(i)));
        }
        // 1 newer session for another user - must not show up
        User otherUser = createUser();
        sessions.save(session(otherUser, 1500, start.plusDays(30)));

        List<ReadingSession> result = sessionService.getSessionsForUser(user.getId());

        // Only this user's sessions, newest first (ORDER BY date DESC in MySQL)
        assertThat(result)
                .extracting(ReadingSession::getWpm)
                .containsExactly(340, 330, 320, 310, 300, 1000, 1000);

        // Recommendation uses only the 5 newest (LIMIT 5 in MySQL): (340+330+320+310+300) / 5 = 320.
        // With all 7 sessions it would be 510, with the other user's session in the top 5 it would be 560.
        assertThat(statisticsService.getRecommendedWpm(user.getId())).isEqualTo(320);
    }

    private RecordSessionRequest request(int wpm, int wordsRead, int durationSeconds, Integer score) {
        return new RecordSessionRequest(user.getId(), text.getId(), wpm, wordsRead, durationSeconds, score);
    }

    private ReadingSession session(User owner, int wpm, LocalDateTime date) {
        return ReadingSession.builder()
                .user(owner)
                .text(text)
                .wpm(wpm)
                .wordsRead(10)
                .durationSeconds(60)
                .date(date)
                .build();
    }

    private int countRows(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private int bookmarkPosition() {
        return jdbc.queryForObject(
                "SELECT word_position FROM bookmarks WHERE user_id = ? AND text_id = ?",
                Integer.class, user.getId(), text.getId());
    }
}
