package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * The twelve service settings of one player on one game day (round 11 brief S-b): a missing service is 0.
 * {@link #points()} is {@code S[c]}, the signed characteristic points of every service; {@link #costPerPassenger()}
 * is {@code Σ setting × costPerStep} (may be negative).
 */
public record ServiceSettings(Map<ServiceId, Integer> settings) {

    public static final String INVALID = "operations.invalid_service_settings";
    public static final ServiceSettings NEUTRAL = new ServiceSettings(Map.of());

    public ServiceSettings {
        Preconditions.requireNonNull(settings, INVALID, "settings are required");
        EnumMap<ServiceId, Integer> copy = new EnumMap<>(ServiceId.class);
        for (ServiceId id : ServiceId.values()) {
            int s = settings.getOrDefault(id, 0);
            Preconditions.require(ServiceCatalogue.isValidSetting(s), INVALID, id + " setting must be -2..2");
            copy.put(id, s);
        }
        settings = Collections.unmodifiableMap(copy);
    }

    public int of(ServiceId id) {
        return settings.get(id);
    }

    /** {@code S[c]} for every characteristic (0 when no service touches it). */
    public Map<Characteristic, Integer> points() {
        EnumMap<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            points.put(c, 0);
        }
        for (PassengerService service : ServiceCatalogue.ALL) {
            service.points(of(service.serviceId())).forEach((c, p) -> points.merge(c, p, Integer::sum));
        }
        return Collections.unmodifiableMap(points);
    }

    /** {@code Σ setting × costPerStep}, CASH per passenger (negative = saving). */
    public long costPerPassenger() {
        long cost = 0;
        for (PassengerService service : ServiceCatalogue.ALL) {
            cost += service.costPerPassenger(of(service.serviceId()));
        }
        return cost;
    }
}
