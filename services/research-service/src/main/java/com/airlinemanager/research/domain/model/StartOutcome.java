package com.airlinemanager.research.domain.model;

import java.util.Optional;

/** The answer to a start: the research now waits for its payment ({@code requestId}) or runs (free). */
public record StartOutcome(ResearchId researchId, RequestId requestId, ItemStatus status) {

    public Optional<RequestId> request() {
        return Optional.ofNullable(requestId);
    }
}
