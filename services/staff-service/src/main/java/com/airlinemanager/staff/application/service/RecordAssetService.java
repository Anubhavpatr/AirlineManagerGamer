package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.application.port.out.GameClockRepository;
import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.application.port.out.ProcessedEvents;
import com.airlinemanager.staff.application.port.out.StaffedAssets;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.GameClock;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.StaffedAsset;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

/**
 * An asset event into the player's workforce (round 10 brief, A), in one transaction with the inbox row. Lock
 * order: inbox PK, then the workforce row ({@code PESSIMISTIC_WRITE}; absent: advisory xact lock
 * {@code staff.workforce:<playerId>} and a second locked read), then the {@code staffed_asset} row (insert
 * {@code ON CONFLICT DO NOTHING}, or {@code PESSIMISTIC_WRITE} for a removal), then, only when the workforce is
 * created, the {@code payroll_cursor} insert ({@code ON CONFLICT DO NOTHING}). The replica row is the guard of the
 * jobs delta (decision D4): an asset adds its jobs once and removes them once; a removal of an unknown asset
 * leaves a tombstone (D5).
 */
public class RecordAssetService implements RecordAssetUseCase {

    private final WorkforceRepository workforces;
    private final StaffedAssets assets;
    private final PayrollRepository payroll;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final PlayerTerms terms;
    private final Clock clock;

    public RecordAssetService(WorkforceRepository workforces, StaffedAssets assets, PayrollRepository payroll,
                              ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                              GameClockRepository clocks, PlayerTerms terms, Clock clock) {
        this.workforces = workforces;
        this.assets = assets;
        this.payroll = payroll;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.terms = terms;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Outcome assetOpened(AssetFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant now = clock.instant();
        Optional<Workforce> existing = lockWorkforce(f);
        if (!assets.insertIfAbsent(StaffedAsset.open(f.playerId(), f.kind(), f.assetId(), f.jobs(), now))) {
            return Outcome.ALREADY_KNOWN;
        }
        Wages wages = terms.of(f.playerId()).wages(); // read under the lock
        Workforce workforce = existing.orElseGet(() -> Workforce.start(f.playerId(), wages));
        workforce.assetAdded(f.kind(), f.jobs(), wages, now);
        if (existing.isEmpty()) {
            workforces.insert(workforce);
            payroll.insertIfAbsent(PayrollCursor.start(f.playerId(), today(now)));
        } else {
            workforces.save(workforce);
        }
        eventPublisher.publish(workforce.pullDomainEvents());
        return Outcome.APPLIED;
    }

    @Override
    @Transactional
    public Outcome assetRemoved(AssetFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant now = clock.instant();
        Optional<Workforce> existing = lockWorkforce(f);
        Optional<StaffedAsset> row = assets.findForUpdate(f.kind(), f.assetId());
        if (row.isEmpty()) {
            assets.insertIfAbsent(StaffedAsset.tombstone(f.playerId(), f.kind(), f.assetId(), now));
            return Outcome.TOMBSTONED;
        }
        if (row.get().removed()) {
            return Outcome.ALREADY_KNOWN;
        }
        assets.markRemoved(f.kind(), f.assetId(), now);
        if (existing.isEmpty()) {
            return Outcome.APPLIED; // cannot happen: an open asset was added to a workforce
        }
        Workforce workforce = existing.get();
        workforce.assetRemoved(f.kind(), row.get().jobs(), terms.of(f.playerId()).wages(), now);
        workforces.save(workforce);
        eventPublisher.publish(workforce.pullDomainEvents());
        return Outcome.APPLIED;
    }

    private Optional<Workforce> lockWorkforce(AssetFact f) {
        Optional<Workforce> found = workforces.findByIdForUpdate(f.playerId());
        if (found.isPresent()) {
            return found;
        }
        workforces.lockFirstInsert(f.playerId());
        return workforces.findByIdForUpdate(f.playerId());
    }

    private Optional<LocalDate> today(Instant now) {
        GameClock gameClock = clocks.current();
        return gameClock.isStarted() ? Optional.of(gameClock.gameDayAt(now)) : Optional.empty();
    }
}
