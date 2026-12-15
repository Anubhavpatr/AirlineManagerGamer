package com.airlinemanager.research.adapter.in.web;

import com.airlinemanager.research.application.port.in.ItemView;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;

import java.time.Instant;
import java.util.List;

/**
 * One research item for the player (frozen contract plus the additive {@code requiresGeneral}).
 * {@code startedAt} / {@code completesAt}: ISO-8601 UTC while running and once done, else null.
 */
record ItemResponse(String researchId, String track, int level, String kind, String name, long cost,
                    long durationSeconds, List<String> prerequisites, String status, List<EffectDto> effects,
                    GeneralRequirementDto requiresGeneral, String startedAt, String completesAt) {

    record EffectDto(String kind, String ref, Long value) {
        static EffectDto from(Effect e) {
            return new EffectDto(e.kind().name(), e.ref(), e.value());
        }
    }

    /** At least {@code count} non-bonus GENERAL items of {@code level} must be DONE. */
    record GeneralRequirementDto(int level, int count) {
    }

    static ItemResponse from(ItemView view) {
        ResearchItem item = view.item();
        return new ItemResponse(item.id().value(), item.track().name(), item.level(), item.kind().name(), item.name(),
                item.cost(), view.duration().toSeconds(), item.prerequisites().stream().map(ResearchId::value).toList(),
                view.status().name(), item.effects().stream().map(EffectDto::from).toList(),
                item.generalRequirement().map(r -> new GeneralRequirementDto(r.level(), r.count())).orElse(null),
                iso(view.startedAt()), iso(view.completesAt()));
    }

    static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
