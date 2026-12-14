package com.airlinemanager.progression.adapter.in.scheduling;

import com.airlinemanager.joblease.JobLeases;
import org.slf4j.Logger;

/** Shared bit of the jobs: a failed release is logged, the lease then simply expires. */
final class Leases {

    private Leases() {
    }

    static void releaseQuietly(JobLeases leases, String name, Logger log) {
        try {
            leases.release(name);
        } catch (RuntimeException e) {
            log.warn("Could not release lease {}; it expires on its own", name, e);
        }
    }
}
