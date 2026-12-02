package bbzbl_it_m450.speedreader.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import bbzbl_it_m450.speedreader.model.Bookmark;
import bbzbl_it_m450.speedreader.model.Text;
import bbzbl_it_m450.speedreader.model.User;
import bbzbl_it_m450.speedreader.repository.BookmarkRepository;
import bbzbl_it_m450.speedreader.service.ReadingSessionService;
import bbzbl_it_m450.speedreader.service.dto.RecordSessionRequest;

/**
 * Focus area 2 – T-014 Rollback bei Fehler (Atomicity), docs/PLAN-LB2.md §5.2.
 *
 * Own class: the BookmarkRepository is replaced by a Mockito mock whose save() fails, so
 * recordSession() breaks AFTER the session was saved. Users, texts and sessions use the real MySQL.
 * Expected: all or nothing - the session must not stay in the database.
 */
class TransactionRollbackIT extends AbstractMySqlIT {

    @MockitoBean
    private BookmarkRepository failingBookmarks;

    @Autowired
    private ReadingSessionService sessionService;

    @Test
    @DisplayName("T-014 Rollback bei Fehler (Atomicity)")
    void rollsBackSessionWhenBookmarkSaveFails() {
        User user = createUser();
        Text text = createText(100);
        when(failingBookmarks.save(any(Bookmark.class)))
                .thenThrow(new IllegalStateException("simulated failure while saving the bookmark"));
        RecordSessionRequest request = new RecordSessionRequest(user.getId(), text.getId(), 300, 50, 120, 80);

        assertThatThrownBy(() -> sessionService.recordSession(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simulated failure");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM reading_sessions", Integer.class))
                .as("no session may stay in the database when the bookmark could not be saved")
                .isZero();
    }
}
