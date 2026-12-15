package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The training areas as a domain constant, not a table (round 12 brief T-b): each area's label (ours) and the three
 * characteristics A, B, C it feeds (source: three per area; which ones are ours).
 *
 * <table>
 *   <tr><th>area</th><th>label</th><th>A</th><th>B</th><th>C</th></tr>
 *   <tr><td>GROUND</td><td>Ground operations</td><td>RELIABILITY</td><td>SAFETY</td><td>VALUE_FOR_MONEY</td></tr>
 *   <tr><td>CABIN</td><td>Cabin service</td><td>COMFORT</td><td>ONBOARD_EXPERIENCE</td><td>SAFETY</td></tr>
 *   <tr><td>COMMERCIAL</td><td>Sales and partners</td><td>EXTRAS</td><td>VALUE_FOR_MONEY</td><td>COMFORT</td></tr>
 *   <tr><td>TECHNICAL</td><td>Engineering</td><td>SAFETY</td><td>RELIABILITY</td><td>ONBOARD_EXPERIENCE</td></tr>
 * </table>
 */
public final class TrainingAreas {

    public static final String INVALID = "staff.invalid_area";

    /** An area's label and its characteristics in A, B, C order. */
    public record Definition(TrainingArea area, String label, List<Characteristic> characteristics) {
    }

    private static final Map<TrainingArea, Definition> TABLE = new EnumMap<>(Map.of(
            TrainingArea.GROUND, new Definition(TrainingArea.GROUND, "Ground operations",
                    List.of(Characteristic.RELIABILITY, Characteristic.SAFETY, Characteristic.VALUE_FOR_MONEY)),
            TrainingArea.CABIN, new Definition(TrainingArea.CABIN, "Cabin service",
                    List.of(Characteristic.COMFORT, Characteristic.ONBOARD_EXPERIENCE, Characteristic.SAFETY)),
            TrainingArea.COMMERCIAL, new Definition(TrainingArea.COMMERCIAL, "Sales and partners",
                    List.of(Characteristic.EXTRAS, Characteristic.VALUE_FOR_MONEY, Characteristic.COMFORT)),
            TrainingArea.TECHNICAL, new Definition(TrainingArea.TECHNICAL, "Engineering",
                    List.of(Characteristic.SAFETY, Characteristic.RELIABILITY, Characteristic.ONBOARD_EXPERIENCE))));

    private TrainingAreas() {
    }

    public static Definition of(TrainingArea area) {
        Preconditions.requireNonNull(area, INVALID, "area is required");
        return TABLE.get(area);
    }

    /** The area's characteristics A, B, C. */
    public static List<Characteristic> characteristics(TrainingArea area) {
        return of(area).characteristics();
    }

    /** All four, in T-b order. */
    public static List<Definition> all() {
        return List.copyOf(TABLE.values());
    }
}
