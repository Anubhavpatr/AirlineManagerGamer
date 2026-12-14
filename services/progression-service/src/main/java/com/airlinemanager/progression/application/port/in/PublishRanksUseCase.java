package com.airlinemanager.progression.application.port.in;

/** The rank-publish job's work: one batch per call, one mini transaction. */
public interface PublishRanksUseCase {

    int MAX_BATCH = 25;

    /** Writes {@code RankRecorded} for at most {@code limit} unpublished entries. @return how many */
    int publishBatch(int limit);
}
