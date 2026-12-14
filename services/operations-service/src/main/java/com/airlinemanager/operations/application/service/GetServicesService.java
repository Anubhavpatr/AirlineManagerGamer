package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.GetServicesQuery;
import com.airlinemanager.operations.application.port.in.ServicesView;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ServiceSettingsRepository;
import com.airlinemanager.operations.application.port.out.ServiceUnlocks;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.PassengerService;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceCatalogue;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSettingChange;
import com.airlinemanager.operations.domain.model.ServiceSettings;
import com.airlinemanager.operations.domain.model.ServiceSide;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The player's twelve services (round 11 brief S-d): today's settings, the pending ones, the cooldowns, the unlocks
 * and the totals of today's settings. Plain reads, no locks. Before the game clock starts the game instant is the
 * clock's epoch (as for the spending level) and {@code gameDay} is null.
 */
public class GetServicesService implements GetServicesQuery {

    private final ServiceSettingsRepository settings;
    private final ServiceUnlocks unlocks;
    private final GameClockRepository clocks;
    private final Duration cooldown;
    private final Clock clock;

    public GetServicesService(ServiceSettingsRepository settings, ServiceUnlocks unlocks, GameClockRepository clocks,
                              Duration cooldown, Clock clock) {
        this.settings = settings;
        this.unlocks = unlocks;
        this.clocks = clocks;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ServicesView services(PlayerId playerId) {
        GameClock gameClock = clocks.current();
        Instant gameNow = gameClock.gameTimeAt(clock.instant());
        LocalDate today = GameCalendar.dayOf(gameNow);
        ServiceSettings inForce = settings.settingsOn(playerId, today);
        Map<ServiceId, ServiceSettingChange> newest = settings.findNewest(playerId);
        Map<ServiceId, Set<ServiceSide>> unlocked = unlocks.all(playerId);
        List<ServicesView.Line> lines = new ArrayList<>();
        for (PassengerService service : ServiceCatalogue.ALL) {
            ServiceId id = service.serviceId();
            ServiceSettingChange last = newest.get(id);
            boolean pending = last != null && last.effectiveFrom().isAfter(today);
            Instant changeableAt = ServiceSettingChange.changeableAt(Optional.ofNullable(last), cooldown, gameNow)
                    .orElse(null);
            Set<ServiceSide> sides = unlocked.getOrDefault(id, Set.of());
            lines.add(new ServicesView.Line(id, service.group(), inForce.of(id), pending ? last.setting() : null,
                    pending ? last.effectiveFrom() : null, changeableAt, sides.contains(ServiceSide.BUDGET),
                    sides.contains(ServiceSide.PREMIUM)));
        }
        return new ServicesView(gameClock.isStarted() ? today : null, lines, inForce.points(),
                inForce.costPerPassenger());
    }
}
