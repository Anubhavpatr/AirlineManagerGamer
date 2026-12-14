package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingRequest;

/**
 * Trains workers one step up in an area (round 12 brief T-c): the debit goes to the wallet; the answer completes it.
 *
 * @throws com.airlinemanager.staff.domain.exception.InvalidAreaException                {@code staff.invalid_area}
 * @throws com.airlinemanager.staff.domain.exception.InvalidTrainingStepException        {@code staff.invalid_training_step}
 * @throws com.airlinemanager.staff.domain.exception.InvalidWorkersException             {@code staff.invalid_workers}
 * @throws com.airlinemanager.staff.domain.exception.TrainingPendingException            {@code staff.training_pending}
 * @throws com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException {@code staff.not_enough_trainable_workers}
 */
public interface TrainStaffUseCase {

    TrainingRequest train(PlayerId playerId, String area, String step, Integer workers);
}
