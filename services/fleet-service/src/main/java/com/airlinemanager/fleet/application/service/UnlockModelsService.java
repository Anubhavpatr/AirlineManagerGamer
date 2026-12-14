package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.DiscountCaps;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Keeps {@code player_unlocked_model} from {@code AIRCRAFT_UNLOCK} effects, in one transaction with the
 * inbox row. Locks: none besides the inbox PK and the replica PK ({@code ON CONFLICT DO NOTHING}); an unlock
 * is monotonic, so order and duplicates do not matter. A ref that names no gated model (malformed, unknown to
 * this catalogue, or open from the start) is ignored, never an error: the research tree may be ahead of fleet.
 *
 * <p>A {@code PURCHASE_DISCOUNT_CAP_BP} value (round 11, ADR 0039) raises the player's cap replica: the row is
 * inserted with the base cap ({@code ON CONFLICT DO NOTHING}), locked with {@code PESSIMISTIC_WRITE}, and
 * raised only if the new total is larger (largest wins, so order and duplicates do not matter). This is the
 * only row lock of the transaction.
 */
public class UnlockModelsService implements UnlockModelsUseCase {

    private final AircraftModelCatalogue catalogue;
    private final ModelUnlocks unlocks;
    private final DiscountCaps caps;
    private final ProcessedEvents processedEvents;

    public UnlockModelsService(AircraftModelCatalogue catalogue, ModelUnlocks unlocks, DiscountCaps caps,
                               ProcessedEvents processedEvents) {
        this.catalogue = catalogue;
        this.unlocks = unlocks;
        this.caps = caps;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome researchCompleted(ResearchCompletedFact fact) {
        if (!processedEvents.markProcessed(fact.eventId())) {
            return new Outcome(true, 0, 0);
        }
        int unlocked = 0;
        int ignored = 0;
        for (String ref : fact.unlockedModelRefs()) {
            Optional<AircraftModel> model = gatedModel(ref);
            if (model.isEmpty()) {
                ignored++;
            } else if (unlocks.unlock(fact.playerId(), model.get().id(), fact.researchId(), fact.occurredAt())) {
                unlocked++;
            }
        }
        return new Outcome(false, unlocked, ignored, raiseCap(fact));
    }

    private boolean raiseCap(ResearchCompletedFact fact) {
        Integer capBp = fact.discountCapBp();
        if (capBp == null || !PurchaseDiscountCap.isValidCap(capBp)) {
            return false;
        }
        PurchaseDiscountCap current = caps.lockOrCreate(fact.playerId());
        Optional<PurchaseDiscountCap> raised = current.raisedTo(capBp, fact.occurredAt());
        raised.ifPresent(caps::save);
        return raised.isPresent();
    }

    private Optional<AircraftModel> gatedModel(String ref) {
        if (ref == null) {
            return Optional.empty();
        }
        AircraftModelId id;
        try {
            id = new AircraftModelId(ref);
        } catch (InvariantViolationException e) {
            return Optional.empty();
        }
        return catalogue.findById(id).filter(AircraftModel::isGated);
    }
}
