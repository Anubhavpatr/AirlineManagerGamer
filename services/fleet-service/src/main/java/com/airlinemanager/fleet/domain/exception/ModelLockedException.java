package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The model is gated by a research the player has not completed (round 8, ADR 0028). */
public class ModelLockedException extends DomainException {

    public static final String CODE = "fleet.model_locked";

    private final String unlockResearchId;

    public ModelLockedException(String modelId, String unlockResearchId) {
        super(CODE, "Aircraft model " + modelId + " is locked until research " + unlockResearchId + " is done");
        this.unlockResearchId = unlockResearchId;
    }

    /** The research that unlocks the model, e.g. {@code AIR-MR-170}. */
    public String unlockResearchId() {
        return unlockResearchId;
    }
}
