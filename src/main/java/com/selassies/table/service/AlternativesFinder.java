package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.dto.AlternativesResponse;
import com.selassies.table.dto.FreeTableResponse;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.Sitting;
import com.selassies.table.model.TableSitting;
import com.selassies.table.repository.DiningTableRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

// Turns a "table taken" into "but these are free". Every suggestion follows the same rules as a
// booking on the booking-requests endpoint: within opening hours, after now, and free for a full
// sitting.
@Service
public class AlternativesFinder {

    private static final Duration STEP = Duration.ofMinutes(30);
    private static final long STEPS_IN_A_DAY = Duration.ofDays(1).dividedBy(STEP);
    private static final int MAX_SUGGESTIONS = 3;

    private final TableAvailability availability;
    private final DiningTableRepository tables;
    private final ReservationRules rules;
    private final Clock clock;

    public AlternativesFinder(TableAvailability availability, DiningTableRepository tables,
                              ReservationRules rules, Clock clock) {
        this.availability = availability;
        this.tables = tables;
        this.rules = rules;
        this.clock = clock;
    }

    public AlternativesResponse findFor(Reservation refused) {
        return new AlternativesResponse(freeTimesAtSameTable(refused),
                freeTablesAtSameTime(refused));
    }

    // Steps outwards from the requested time, earlier before later on a tie, so the nearest
    // free times come first.
    private List<LocalTime> freeTimesAtSameTable(Reservation refused) {
        return Stream.iterate(1L, step -> step + 1)
                .limit(STEPS_IN_A_DAY)
                .flatMap(step -> Stream.of(refused.start().minus(STEP.multipliedBy(step)),
                        refused.start().plus(STEP.multipliedBy(step))))
                .filter(start -> start.toLocalDate().equals(refused.getDate()))
                .filter(this::isBookable)
                .filter(start -> isFree(refused.getTableId(), start, refused))
                .limit(MAX_SUGGESTIONS)
                .map(LocalDateTime::toLocalTime)
                .toList();
    }

    private List<FreeTableResponse> freeTablesAtSameTime(Reservation refused) {
        if (!isBookable(refused.start())) {
            return List.of();
        }
        String area = tables.findById(refused.getTableId()).map(DiningTable::getArea).orElseThrow();
        return tables.findAll().stream()
                .filter(table -> !table.getId().equals(refused.getTableId()))
                .filter(table -> table.getSeats() >= refused.getPartySize())
                .filter(table -> isFree(table.getId(), refused.start(), refused))
                .sorted(Comparator.comparing((DiningTable table) -> !table.getArea().equals(area))
                        .thenComparing(DiningTable::getId))
                .limit(MAX_SUGGESTIONS)
                .map(table -> new FreeTableResponse(table.getId(), table.getSeats(),
                        table.getArea()))
                .toList();
    }

    private boolean isBookable(LocalDateTime start) {
        return start.isAfter(LocalDateTime.now(clock))
                && rules.isWithinOpeningHours(start.toLocalTime());
    }

    private boolean isFree(Long tableId, LocalDateTime start, Reservation refused) {
        Sitting sitting = Sitting.startingAt(start, rules.sittingDuration());
        return availability.isFree(new TableSitting(tableId, sitting), refused.getId());
    }
}
