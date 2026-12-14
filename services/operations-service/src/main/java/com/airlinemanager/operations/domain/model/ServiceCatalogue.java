package com.airlinemanager.operations.domain.model;

import java.util.List;

import static com.airlinemanager.operations.domain.model.Characteristic.COMFORT;
import static com.airlinemanager.operations.domain.model.Characteristic.EXTRAS;
import static com.airlinemanager.operations.domain.model.Characteristic.ONBOARD_EXPERIENCE;
import static com.airlinemanager.operations.domain.model.Characteristic.RELIABILITY;
import static com.airlinemanager.operations.domain.model.Characteristic.SAFETY;
import static com.airlinemanager.operations.domain.model.Characteristic.VALUE_FOR_MONEY;

/**
 * The passenger services catalogue (round 11 brief S-a, ADR 0038): a constant, not a table. Three groups of four;
 * settings −2..+2, the middle one neutral (source); ±1 open to everyone, ±2 locked until the matching research
 * (source: locked settings come from research; which ones are ours).
 */
public final class ServiceCatalogue {

    public static final int MIN_SETTING = -2;
    public static final int MAX_SETTING = 2;
    /** Settings at or beyond this absolute value need the side's unlock. */
    public static final int LOCKED_FROM = 2;

    public static final List<PassengerService> ALL = List.of(
            new PassengerService(ServiceId.DESKS, ServiceGroup.GROUND, "Desks and queues", RELIABILITY, 12, VALUE_FOR_MONEY, 6, 1),
            new PassengerService(ServiceId.LOUNGES, ServiceGroup.GROUND, "Lounges", COMFORT, 14, VALUE_FOR_MONEY, 7, 2),
            new PassengerService(ServiceId.BAGGAGE, ServiceGroup.GROUND, "Baggage handling", RELIABILITY, 10, VALUE_FOR_MONEY, 5, 1),
            new PassengerService(ServiceId.GATES, ServiceGroup.GROUND, "Gate service", ONBOARD_EXPERIENCE, 8, VALUE_FOR_MONEY, 4, 1),
            new PassengerService(ServiceId.SEAT_PITCH, ServiceGroup.CABIN, "Seat pitch", COMFORT, 16, VALUE_FOR_MONEY, 8, 2),
            new PassengerService(ServiceId.CATERING, ServiceGroup.CABIN, "Catering", ONBOARD_EXPERIENCE, 14, VALUE_FOR_MONEY, 7, 2),
            new PassengerService(ServiceId.ENTERTAINMENT, ServiceGroup.CABIN, "In-flight entertainment", ONBOARD_EXPERIENCE, 12, VALUE_FOR_MONEY, 6, 1),
            new PassengerService(ServiceId.CREW_RATIO, ServiceGroup.CABIN, "Cabin crew ratio", SAFETY, 10, VALUE_FOR_MONEY, 5, 2),
            new PassengerService(ServiceId.STOPOVERS, ServiceGroup.PARTNERS, "Stopover stays", EXTRAS, 14, VALUE_FOR_MONEY, 6, 1),
            new PassengerService(ServiceId.RAIL_LINKS, ServiceGroup.PARTNERS, "Rail and coach links", EXTRAS, 10, VALUE_FOR_MONEY, 4, 1),
            new PassengerService(ServiceId.CLUB, ServiceGroup.PARTNERS, "Frequent-flyer club", EXTRAS, 12, VALUE_FOR_MONEY, 5, 1),
            new PassengerService(ServiceId.SAFETY_AUDITS, ServiceGroup.PARTNERS, "Safety audits", SAFETY, 14, VALUE_FOR_MONEY, 5, 1));

    private ServiceCatalogue() {
    }

    public static PassengerService of(ServiceId id) {
        return ALL.get(id.ordinal());
    }

    /** −2..+2. */
    public static boolean isValidSetting(int setting) {
        return setting >= MIN_SETTING && setting <= MAX_SETTING;
    }

    /** ±2: needs the side's unlock. */
    public static boolean isLocked(int setting) {
        return Math.abs(setting) >= LOCKED_FROM;
    }
}
