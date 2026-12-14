package com.gonza.quejugamos.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.gonza.quejugamos.metrics.MetricsReport.Status;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class MetricsReportTest {

    static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");
    static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static MetricCase opened(long user, long game, String acceptedAt, String reachedOn) {
        return new MetricCase(user, "U" + user, game, "G" + game, Instant.parse(acceptedAt), false,
                reachedOn == null ? null : LocalDate.parse(reachedOn), 0, null);
    }

    private static MetricCase chosen(long user, long game, long rec, String acceptedAt, String reachedOn) {
        return new MetricCase(user, "U" + user, game, "G" + game, Instant.parse(acceptedAt), true,
                reachedOn == null ? null : LocalDate.parse(reachedOn), 0, rec);
    }

    @Test
    void reachedPendingAndNotReached() {
        assertThat(MetricsReport.status(opened(1, 1, "2026-12-10T10:00:00Z", "2026-12-13"), NOW)).isEqualTo(Status.REACHED);
        assertThat(MetricsReport.status(opened(1, 2, "2026-12-10T10:00:00Z", null), NOW)).isEqualTo(Status.NOT_REACHED);
        assertThat(MetricsReport.status(opened(1, 3, "2026-12-20T10:00:00Z", null), NOW)).isEqualTo(Status.PENDING);
    }

    @Test
    void theRateOnlyCountsClosedCasesSoTheStartDoesNotLookLikeAFailure() {
        MetricsReport r = MetricsReport.of(List.of(
                opened(1, 1, "2026-12-10T10:00:00Z", "2026-12-12"),
                opened(1, 2, "2026-12-10T10:00:00Z", null),
                opened(1, 3, "2026-12-28T10:00:00Z", null),
                opened(1, 4, "2026-12-29T10:00:00Z", null)), CLOCK);

        assertThat(r.overall()).isEqualTo(new MetricsReport.Tally(1, 1, 2, 0.5));
    }

    @Test
    void withNothingClosedThereIsNoRateYet() {
        assertThat(MetricsReport.of(List.of(opened(1, 1, "2026-12-29T10:00:00Z", null)), CLOCK).overall().rate()).isNull();
    }

    @Test
    void openedAndChosenInAGroupAreReportedApart() {
        MetricsReport r = MetricsReport.of(List.of(
                opened(1, 1, "2026-12-01T10:00:00Z", null),
                chosen(2, 2, 50, "2026-12-01T10:00:00Z", "2026-12-03")), CLOCK);

        assertThat(r.opened().rate()).isEqualTo(0.0);
        assertThat(r.chosen().rate()).isEqualTo(1.0);
    }

    @Test
    void aGroupSucceedsWhenAtLeastHalfReachTwoHours() {
        MetricsReport r = MetricsReport.of(List.of(
                // Sala 50: 2 de 3 llegaron.
                chosen(1, 7, 50, "2026-12-01T10:00:00Z", "2026-12-02"),
                chosen(2, 7, 50, "2026-12-01T10:00:00Z", "2026-12-05"),
                chosen(3, 7, 50, "2026-12-01T10:00:00Z", null),
                // Sala 51: 1 de 4 llego y ya cerro.
                chosen(1, 8, 51, "2026-12-01T10:00:00Z", "2026-12-02"),
                chosen(2, 8, 51, "2026-12-01T10:00:00Z", null),
                chosen(3, 8, 51, "2026-12-01T10:00:00Z", null),
                chosen(4, 8, 51, "2026-12-01T10:00:00Z", null),
                // Sala 52: recien elegido, todavia puede llegar.
                chosen(1, 9, 52, "2026-12-29T10:00:00Z", null),
                chosen(2, 9, 52, "2026-12-29T10:00:00Z", null)), CLOCK);

        assertThat(r.groups()).isEqualTo(new MetricsReport.GroupTally(1, 1, 1, 0.5));
    }

    @Test
    void closedCasesAreCountedByTheWeekTheyWereChosen() {
        MetricsReport r = MetricsReport.of(List.of(
                opened(1, 1, "2026-12-01T10:00:00Z", "2026-12-02"),
                opened(1, 2, "2026-12-03T10:00:00Z", null),
                opened(1, 3, "2026-12-09T10:00:00Z", "2026-12-10"),
                opened(1, 4, "2026-12-29T10:00:00Z", null)), CLOCK);

        assertThat(r.weeks()).containsExactly(
                new MetricsReport.Week(LocalDate.parse("2026-11-30"), 1, 1),
                new MetricsReport.Week(LocalDate.parse("2026-12-07"), 1, 0));
    }

    @Test
    void recentShowsTheNewestFirst() {
        MetricsReport r = MetricsReport.of(List.of(
                opened(1, 1, "2026-12-01T10:00:00Z", null),
                opened(1, 2, "2026-12-29T10:00:00Z", null)), CLOCK);

        assertThat(r.recent()).extracting(MetricsReport.Recent::gameName).containsExactly("G2", "G1");
    }
}
