package com.airlinemanager.operations.application.port.in;

/** Keeps the {@code training_points_history} replica from staff's {@code TrainingPointsChanged} (round 12, T-f). */
public interface ReplicateTrainingPointsUseCase {

    enum Outcome { INSERTED, UPDATED, STALE_EVENT, DUPLICATE_EVENT }

    Outcome trainingPointsChanged(TrainingPointsFact fact);
}
