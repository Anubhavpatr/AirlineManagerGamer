package com.airlinemanager.research.adapter.out.persistence;

import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.GeneralRequirement;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchKind;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.Track;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;

/** Builds the {@link ResearchTree} from {@code research_item} and {@code research_prerequisite} (plain reads). */
@Repository
class ResearchCataloguePersistenceAdapter implements ResearchCatalogue {

    private final ResearchItemSpringDataRepository repository;

    ResearchCataloguePersistenceAdapter(ResearchItemSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public ResearchTree tree() {
        return new ResearchTree(repository.findAllWithPrerequisites().stream()
                .map(ResearchCataloguePersistenceAdapter::toDomain).toList());
    }

    static ResearchItem toDomain(ResearchItemJpaEntity e) {
        GeneralRequirement requirement = e.getGeneralLevel() == null ? null
                : new GeneralRequirement(e.getGeneralLevel(), e.getGeneralCount());
        return new ResearchItem(new ResearchId(e.getResearchId()), Track.valueOf(e.getTrack()), e.getLevel(),
                ResearchKind.valueOf(e.getKind()), e.getName(), e.getCost(), Duration.ofSeconds(e.getDurationSeconds()),
                e.getPrerequisites().stream().sorted().map(ResearchId::new).toList(), requirement,
                effects(e));
    }

    /** The seeded effect, and a second one of the same kind when {@code second_effect_ref} is set (round 13, V3). */
    private static List<Effect> effects(ResearchItemJpaEntity e) {
        EffectKind kind = EffectKind.valueOf(e.getEffectKind());
        Effect first = new Effect(kind, e.getEffectRef(), e.getEffectValue());
        return e.getSecondEffectRef() == null ? List.of(first)
                : List.of(first, new Effect(kind, e.getSecondEffectRef(), e.getEffectValue()));
    }
}
